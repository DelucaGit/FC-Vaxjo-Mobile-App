package se.fcvaxjo.api.service;

import static se.fcvaxjo.api.security.UserReadAccess.userNotFound;
import static se.fcvaxjo.api.text.Text.trimToNull;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import se.fcvaxjo.api.DTO.NewParentRequest;
import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.model.RolePolicy;
import se.fcvaxjo.api.model.Role;
import se.fcvaxjo.api.model.Team;
import se.fcvaxjo.api.repository.RoleRepository;
import se.fcvaxjo.api.repository.TeamCoachRepository;
import se.fcvaxjo.api.repository.TeamRepository;
import se.fcvaxjo.api.repository.UserRepository;
import se.fcvaxjo.api.security.Caller;
import se.fcvaxjo.api.security.CallerAccess;
import se.fcvaxjo.api.security.PasswordChange;
import se.fcvaxjo.api.security.RoleLookup;
import se.fcvaxjo.api.security.UserReadAccess;

@Service
public class UserService {

    private static final String TEMP_PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    private static final int TEMP_PASSWORD_LENGTH = 10;

    private static final String MANAGE_PLAYERS_DENIED =
            "Bara admin, ordförande eller lagets tränare kan hantera lagets spelare.";

    /**
     * A parent with no child is not on a team, so team_coaches cannot limit a coach.
     * Decision (b): a coach may create a parent only together with an active player
     * on a team they train. A parent on its own is 400, not 403. 403 is for a role
     * the coach may not create at all. Admin and chairman may still create a parent
     * with no child.
     */
    private static final String STANDALONE_PARENT_DENIED =
            "En tränare kan inte skapa en förälder ensam. Skapa föräldern tillsammans med en spelare i ett lag du är tränare för.";

    private static final String CREATE_DENIED =
            "Bara admin, ordförande eller tränare kan skapa användare. Ordförande kan skapa spelare, föräldrar och tränare. Tränare kan bara skapa spelare.";

    /**
     * One 400 for every duplicate a coach hits, email or phone, own team or not.
     * "E-postadressen används redan." for one case and another sentence for the other
     * would still tell the coach that the person sits outside their team (F7).
     * 400 matches the other create errors. 409 would be a new status that
     * still means "this value is taken". ADMIN and CHAIRMAN keep the exact text.
     */
    private static final String COACH_CREATE_REJECTED = "Det gick inte att skapa användaren.";

    private static final String CANNOT_ADD_EMAIL =
            "Det går inte att lägga till en e-postadress på en spelare som saknar en.";

    /** Same text on create and on role change, so the 403 is easy to recognise. */
    private static final String CHAIRMAN_CANNOT_ASSIGN_CLUB_LEAD =
            "Ordförande kan inte ge rollen admin eller ordförande.";
    private static final String CHAIRMAN_MAY_ONLY_PROMOTE_PLAYER =
            "Ordförande kan bara ändra en spelare till tränare.";
    private static final String CANNOT_CHANGE_OWN_ROLE =
            "Du kan inte ändra din egen roll.";
    private static final String CANNOT_RESET_OWN_PASSWORD =
            "Du kan inte återställa ditt eget lösenord. Byt lösenord i stället.";
    private static final String CHAIRMAN_CANNOT_RESET_CLUB_LEAD =
            "Ordförande kan inte återställa lösenordet för admin eller ordförande.";
    private static final String NO_EMAIL_NO_PASSWORD_RESET =
            "Användaren har ingen e-post och kan inte logga in. Lösenordet kan inte återställas.";
    private static final String NO_EMAIL_NO_ROLE_CHANGE =
            "Användaren har ingen e-post och kan inte logga in. Rollen kan inte ändras.";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final TeamRepository teamRepository;
    private final TeamCoachRepository teamCoachRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final CallerAccess callerAccess;
    private final RoleLookup roleLookup;
    private final SecureRandom secureRandom = new SecureRandom();

    public UserService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            TeamRepository teamRepository,
            TeamCoachRepository teamCoachRepository,
            PasswordEncoder passwordEncoder,
            Clock clock,
            CallerAccess callerAccess,
            RoleLookup roleLookup) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.teamRepository = teamRepository;
        this.teamCoachRepository = teamCoachRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.callerAccess = callerAccess;
        this.roleLookup = roleLookup;
    }

    /**
     * Creates a user with a generated temporary password.
     * A PLAYER may be created without an email and without a parent. A player
     * without an email gets no password, so they cannot log in. Every other
     * role needs an email.
     * ADMIN may create any role, including a parent with no child.
     * CHAIRMAN may create PLAYER, PARENT and COACH. Not ADMIN or another chairman.
     * COACH may create a PLAYER on a team they train. A new parent is allowed only
     * inside that same request, after the team check, so the parent is tied to that child.
     */
    @Transactional
    public CreatedUserResult createUser(String name, String email, String roleName, Integer playerNumber,
            String mobilePhoneNumber, Long parentId, NewParentRequest newParent, Long teamId) {
        assertCallerMayCreate(roleName);

        Role role = roleRepository.findByName(roleName)
                .orElseThrow(() -> new BadRequestException("Rollen finns inte."));

        ClubRole requestedRole = ClubRole.fromName(roleName);
        String parentTemporaryPassword = null;
        Long resolvedParentId = null;
        Long resolvedTeamId = null;
        if (requestedRole == ClubRole.PLAYER) {
            // A player always belongs to one team. Missing team is a bad request, not a permission error.
            if (teamId == null) {
                throw new BadRequestException("Välj ett lag för spelaren.");
            }
            // Refuse before any insert. A coach who does not train this team must not
            // get a new parent row as a side effect of a call we are about to deny.
            assertCanManageTeam(teamId);
            ParentLink parentLink = resolveParentIdForPlayer(parentId, newParent);
            resolvedParentId = parentLink.parentId();
            parentTemporaryPassword = parentLink.temporaryPassword();
            resolvedTeamId = resolveTeamIdForPlayer(teamId);
        } else {
            requireNonBlank(email, "Ange en e-postadress.");
        }

        requireNonBlank(name, "Ange ett namn.");

        Integer shirtNumber = requestedRole == ClubRole.COACH ? null : playerNumber;

        SavedUser saved = saveNewUser(
                name, email, role.getId(), shirtNumber, mobilePhoneNumber, resolvedParentId, resolvedTeamId);
        return new CreatedUserResult(saved.user(), saved.temporaryPassword(), parentTemporaryPassword);
    }

    /** The rule is {@link RolePolicy#create}. This method only picks the error. */
    private void assertCallerMayCreate(String roleName) {
        switch (RolePolicy.create(callerAccess.current().role(), ClubRole.fromName(roleName))) {
            case ALLOWED -> {
                return;
            }
            // Decision (b). A parent row is allowed only as newParent on a player
            // the coach trains. Anything else about that parent is a bad request.
            case PARENT_ONLY_WITH_PLAYER -> throw new BadRequestException(STANDALONE_PARENT_DENIED);
            case CLUB_LEAD_ROLE -> throw new AccessDeniedException(CHAIRMAN_CANNOT_ASSIGN_CLUB_LEAD);
            default -> throw new AccessDeniedException(CREATE_DENIED);
        }
    }

    /**
     * Admin and chairman may manage players on any team.
     * A coach is allowed only for teams they train.
     * Called before we check that the team row exists, for the same reason as trainings:
     * a coach should get 403 for someone else's team id, not 400 "Laget hittades inte.",
     * so the error does not reveal which ids exist.
     */
    private void assertCanManageTeam(Long teamId) {
        if (!callerAccess.canManageTeam(callerAccess.current(), teamId)) {
            throw new AccessDeniedException(MANAGE_PLAYERS_DENIED);
        }
    }

    private Long resolveTeamIdForPlayer(Long teamId) {
        if (teamId == null) {
            throw new BadRequestException("Välj ett lag för spelaren.");
        }
        teamRepository.findById(teamId)
                .orElseThrow(() -> new BadRequestException("Laget hittades inte."));
        return teamId;
    }

    /** A player has at most one parent: an existing one, a new one, or none. */
    private ParentLink resolveParentIdForPlayer(Long parentId, NewParentRequest newParent) {
        boolean hasExisting = parentId != null;
        boolean hasNew = newParent != null;

        if (hasExisting && hasNew) {
            throw new BadRequestException(
                    "En spelare kan bara ha en förälder. Välj en befintlig förälder eller lägg till en ny, inte båda.");
        }
        if (!hasExisting && !hasNew) {
            return new ParentLink(null, null);
        }

        if (hasExisting) {
            AppUser parent = userRepository.findById(parentId)
                    .orElseThrow(() -> new BadRequestException("Föräldern hittades inte."));
            if (roleLookup.roleOf(parent) != ClubRole.PARENT) {
                throw new BadRequestException("Den valda användaren är inte en förälder.");
            }
            if (!parent.isActive()) {
                throw new BadRequestException("Det går inte att koppla en inaktiv förälder.");
            }
            return new ParentLink(parent.getId(), null);
        }

        requireNonBlank(newParent.getName(), "Ange förälderns namn.");
        requireNonBlank(newParent.getEmail(), "Ange förälderns e-postadress.");
        requireNonBlank(newParent.getMobilePhoneNumber(), "Ange förälderns telefonnummer.");

        Role parentRole = roleRepository.findByName("PARENT")
                .orElseThrow(() -> new BadRequestException("Rollen finns inte."));

        SavedUser createdParent = saveNewUser(
                newParent.getName().trim(),
                newParent.getEmail().trim(),
                parentRole.getId(),
                null,
                newParent.getMobilePhoneNumber().trim(),
                null,
                null);
        return new ParentLink(createdParent.user().getId(), createdParent.temporaryPassword());
    }

    /**
     * Saves the row. The caller has already checked that the email is there when it is required.
     * Without an email there is no login, so no password is made and the temporary password is null.
     */
    private SavedUser saveNewUser(String name, String requestedEmail, Long roleId, Integer playerNumber,
            String mobilePhoneNumber, Long parentId, Long teamId) {
        // Blank becomes null. Email is unique, so two players with "" would collide.
        String email = trimToNull(requestedEmail);
        if (email != null && userRepository.findByEmail(email).isPresent()) {
            throw duplicateOnCreate("E-postadressen används redan.");
        }
        if (mobilePhoneNumber != null && !mobilePhoneNumber.isBlank()
                && userRepository.findByMobilePhoneNumber(mobilePhoneNumber).isPresent()) {
            throw duplicateOnCreate("Telefonnumret används redan.");
        }
        // Same shirt check as an update, before the insert (F10).
        // A coach gets the generic create sentence, so the text does not
        // say the number is taken on another team (F7).
        assertShirtAvailable(playerNumber, null);

        AppUser user = new AppUser();
        user.setName(name);
        user.setEmail(email);
        user.setRoleId(roleId);
        user.setPlayerNumber(playerNumber);
        user.setMobilePhoneNumber(mobilePhoneNumber);
        user.setParentId(parentId);
        user.setTeamId(teamId);
        user.setActive(true);
        // #85: the membership starts today. memberUntil stays null while active.
        user.setMemberSince(LocalDate.now(clock));

        String temporaryPassword = null;
        if (email != null) {
            temporaryPassword = generateTemporaryPassword();
            PasswordChange.storeHash(user, passwordEncoder.encode(temporaryPassword));
        }
        // Without a password there is nothing to change.
        user.setMustChangePassword(temporaryPassword != null);

        AppUser saved = userRepository.save(user);
        return new SavedUser(saved, temporaryPassword);
    }

    private String generateTemporaryPassword() {
        StringBuilder builder = new StringBuilder(TEMP_PASSWORD_LENGTH);
        for (int i = 0; i < TEMP_PASSWORD_LENGTH; i++) {
            int index = secureRandom.nextInt(TEMP_PASSWORD_CHARS.length());
            builder.append(TEMP_PASSWORD_CHARS.charAt(index));
        }
        return builder.toString();
    }

    /**
     * ADMIN and CHAIRMAN may see which field is taken. A coach may not (F7).
     */
    private BadRequestException duplicateOnCreate(String staffMessage) {
        if (callerAccess.current().role() == ClubRole.COACH) {
            return new BadRequestException(COACH_CREATE_REJECTED);
        }
        return new BadRequestException(staffMessage);
    }

    /**
     * Update a PLAYER. Team can change but not become null.
     * A player with an email must keep one. A player without an email cannot get one (#307).
     * Parent link can change; parent name/email/phone update the linked PARENT row.
     */
    @Transactional
    public AppUser updatePlayer(Long id, String name, String email, String mobilePhoneNumber,
            Integer playerNumber, Long teamId, Long parentId, String parentName, String parentEmail,
            String parentMobilePhoneNumber) {
        // Missing id and another team are both 403 for a coach (F8).
        AppUser player = loadPlayerTheCallerMayManage(id);
        // Current team before other checks, so a coach of another team gets 403
        // and not a 400 that describes this player's state.
        assertCanManageTeam(player.getTeamId());
        if (roleLookup.roleOf(player) != ClubRole.PLAYER) {
            throw new BadRequestException("Bara en spelare kan ändras här.");
        }
        if (!player.isActive()) {
            throw new BadRequestException("Det går inte att ändra en inaktiv spelare.");
        }

        requireNonBlank(name, "Ange ett namn.");
        String newEmail = emailForUpdate(player, email);
        if (teamId == null) {
            throw new BadRequestException("Välj ett lag. Laget kan bytas men inte tas bort.");
        }
        // The new team too. A coach must not move a player onto a team they do not train.
        assertCanManageTeam(teamId);
        resolveTeamIdForPlayer(teamId);

        assertEmailAvailable(newEmail, player.getId());
        assertPhoneAvailable(mobilePhoneNumber, player.getId());
        assertShirtAvailable(playerNumber, player.getId());

        player.setName(name.trim());
        player.setEmail(newEmail);
        player.setMobilePhoneNumber(trimToNull(mobilePhoneNumber));
        player.setPlayerNumber(playerNumber);
        player.setTeamId(teamId);

        if (parentId != null) {
            AppUser parent = userRepository.findById(parentId)
                    .orElseThrow(() -> new BadRequestException("Föräldern hittades inte."));
            if (roleLookup.roleOf(parent) != ClubRole.PARENT) {
                throw new BadRequestException("Den valda användaren är inte en förälder.");
            }
            if (!parent.isActive()) {
                throw new BadRequestException("Det går inte att koppla en inaktiv förälder.");
            }
            player.setParentId(parentId);
        }

        if (player.getParentId() != null
                && (parentName != null || parentEmail != null || parentMobilePhoneNumber != null)) {
            AppUser parent = getUserById(player.getParentId());
            if (parentName != null && !parentName.isBlank()) {
                parent.setName(parentName.trim());
            }
            if (parentEmail != null) {
                requireNonBlank(parentEmail, "Ange förälderns e-postadress.");
                assertEmailAvailable(parentEmail, parent.getId());
                parent.setEmail(parentEmail.trim());
            }
            if (parentMobilePhoneNumber != null) {
                String phone = trimToNull(parentMobilePhoneNumber);
                if (phone != null) {
                    assertPhoneAvailable(phone, parent.getId());
                }
                parent.setMobilePhoneNumber(phone);
            }
            userRepository.save(parent);
        }

        return userRepository.save(player);
    }

    /** The email to save on a player. Null for a player who has none, because it cannot be added. */
    private String emailForUpdate(AppUser player, String requestedEmail) {
        String email = trimToNull(requestedEmail);
        if (player.getEmail() == null) {
            if (email != null) {
                throw new BadRequestException(CANNOT_ADD_EMAIL);
            }
            return null;
        }
        requireNonBlank(email, "Ange en e-postadress.");
        return email;
    }

    /** Soft-delete a PLAYER (active = false). Row stays in the database. */
    @Transactional
    public AppUser softDeletePlayer(Long id) {
        // Missing id and another team are both 403 for a coach (F8).
        AppUser player = loadPlayerTheCallerMayManage(id);
        // Same team rule as create and update. A player with no team is not "on my team".
        assertCanManageTeam(player.getTeamId());
        if (roleLookup.roleOf(player) != ClubRole.PLAYER) {
            throw new BadRequestException("Bara en spelare kan tas bort på det här sättet.");
        }
        if (!player.isActive()) {
            throw new BadRequestException("Spelaren är redan inaktiv.");
        }
        player.setActive(false);
        // #85: the membership ends today. Kept so old attendance can be traced.
        player.setMemberUntil(LocalDate.now(clock));
        return userRepository.save(player);
    }

    private void assertEmailAvailable(String email, Long currentUserId) {
        if (email == null || email.isBlank()) {
            return;
        }
        userRepository.findByEmail(email.trim()).ifPresent(other -> {
            if (!other.getId().equals(currentUserId)) {
                throw new BadRequestException("E-postadressen används redan.");
            }
        });
    }

    private void assertPhoneAvailable(String mobilePhoneNumber, Long currentUserId) {
        if (mobilePhoneNumber == null || mobilePhoneNumber.isBlank()) {
            return;
        }
        userRepository.findByMobilePhoneNumber(mobilePhoneNumber.trim()).ifPresent(other -> {
            if (!other.getId().equals(currentUserId)) {
                throw new BadRequestException("Telefonnumret används redan.");
            }
        });
    }

    private void assertShirtAvailable(Integer playerNumber, Long currentUserId) {
        if (playerNumber == null) {
            return;
        }
        userRepository.findByPlayerNumber(playerNumber).ifPresent(other -> {
            if (currentUserId == null || !other.getId().equals(currentUserId)) {
                throw shirtAlreadyUsed(currentUserId == null);
            }
        });
    }

    /**
     * ADMIN and CHAIRMAN get the exact sentence. A coach does not, because
     * "already in use" tells them the number exists somewhere in the club (F7).
     * Create uses the same sentence as a duplicate email. Update uses its own
     * sentence so the words still match the action, without naming the shirt.
     */
    private BadRequestException shirtAlreadyUsed(boolean creating) {
        if (callerAccess.current().role() == ClubRole.COACH) {
            if (creating) {
                return new BadRequestException(COACH_CREATE_REJECTED);
            }
            return new BadRequestException("Det gick inte att uppdatera spelaren.");
        }
        return new BadRequestException("Tröjnumret används redan.");
    }

    private void requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new BadRequestException(message);
        }
    }

    /**
     * ADMIN and CHAIRMAN still get 404 when the id is missing.
     * A coach gets 403 for a missing id and for a player on another team.
     * The two answers share one sentence, so a coach cannot scan for ids (F8).
     * The body has no email and no phone, because we throw before any response row.
     */
    private AppUser loadPlayerTheCallerMayManage(Long id) {
        AppUser player = userRepository.findById(id).orElse(null);
        Caller caller = callerAccess.current();
        if (callerAccess.managesEveryTeam(caller)) {
            if (player == null) {
                throw userNotFound();
            }
            return player;
        }
        if (player == null || !callerAccess.canManageTeam(caller, player.getTeamId())) {
            throw new AccessDeniedException(MANAGE_PLAYERS_DENIED);
        }
        return player;
    }

    public AppUser getUserById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(UserReadAccess::userNotFound);
    }

    /** Team display name for responses. Null if the user has no team. */
    public String getTeamName(Long teamId) {
        if (teamId == null) {
            return null;
        }
        return teamRepository.findById(teamId)
                .map(Team::getName)
                .orElse(null);
    }

    /**
     * Replaces the user's role.
     * ADMIN may set any role, including their own.
     * CHAIRMAN may only turn a PLAYER into a COACH, may never set ADMIN or CHAIRMAN,
     * and may not change their own role.
     * Nobody may change the role of a user without an email, because that user cannot log in.
     */
    @Transactional
    public AppUser changeUserRole(Long id, String roleName) {
        AppUser user = getUserById(id);
        Role newRole = roleRepository.findByName(roleName)
                .orElseThrow(() -> new BadRequestException("Rollen finns inte."));

        ClubRole currentRole = roleLookup.roleOf(user);
        ClubRole requestedRole = ClubRole.fromName(newRole.getName());
        assertCallerMayChangeRole(user.getId(), currentRole, requestedRole);
        // After the permission check, so a caller without the right still gets 403.
        requireNonBlank(user.getEmail(), NO_EMAIL_NO_ROLE_CHANGE);

        if (RolePolicy.clearsPlayerFields(currentRole, requestedRole)) {
            clearPlayerOnlyFields(user);
        }
        if (RolePolicy.stopsBeingCoach(currentRole, requestedRole)) {
            teamCoachRepository.deleteByUserId(user.getId());
        }

        user.setRoleId(newRole.getId());
        return userRepository.save(user);
    }

    /** The rule is {@link RolePolicy#changeRole}. This method only picks the error. */
    private void assertCallerMayChangeRole(Long targetUserId, ClubRole currentRole, ClubRole requestedRole) {
        Caller caller = callerAccess.current();
        boolean ownAccount = targetUserId != null && targetUserId.equals(caller.userId());
        switch (RolePolicy.changeRole(caller.role(), ownAccount, currentRole, requestedRole)) {
            case ALLOWED -> {
                return;
            }
            // Only an admin may change their own role. A chairman must not promote themselves.
            case OWN_ACCOUNT -> throw new AccessDeniedException(CANNOT_CHANGE_OWN_ROLE);
            case CLUB_LEAD_ROLE -> throw new AccessDeniedException(CHAIRMAN_CANNOT_ASSIGN_CLUB_LEAD);
            case ONLY_PLAYER_TO_COACH -> throw new AccessDeniedException(CHAIRMAN_MAY_ONLY_PROMOTE_PLAYER);
            default -> throw new AccessDeniedException("Bara admin och ordförande kan ändra roller.");
        }
    }

    /**
     * Gives the user a new temporary password, made the same way as on create.
     * The hash is stored through {@link PasswordChange}, which moves
     * {@code passwordChangedAt}, so every older token stops working.
     * The user must pick a new password at the next login.
     * Returns the plain password. It is shown once and never stored.
     *
     * ADMIN may reset anyone except themselves. CHAIRMAN may not reset an
     * ADMIN or a CHAIRMAN (the same rule as role change), which also covers
     * their own account. An inactive account answers 404, as on read.
     * A user without an email cannot log in, so the reset is refused with 400.
     */
    @Transactional
    public String resetPassword(Long id) {
        AppUser user = getUserById(id);
        if (!user.isActive()) {
            throw userNotFound();
        }
        assertCallerMayResetPassword(user);
        // After the permission check, so a caller without the right still gets 403.
        requireNonBlank(user.getEmail(), NO_EMAIL_NO_PASSWORD_RESET);

        String temporaryPassword = generateTemporaryPassword();
        PasswordChange.storeHash(user, passwordEncoder.encode(temporaryPassword));
        user.setMustChangePassword(true);
        userRepository.save(user);
        return temporaryPassword;
    }

    /** The rule is {@link RolePolicy#resetPassword}. This method only picks the error. */
    private void assertCallerMayResetPassword(AppUser target) {
        Caller caller = callerAccess.current();
        boolean ownAccount = target.getId().equals(caller.userId());
        ClubRole targetRole = ownAccount || caller.role() != ClubRole.CHAIRMAN
                ? null
                : roleLookup.roleOf(target);
        switch (RolePolicy.resetPassword(caller.role(), ownAccount, targetRole)) {
            case ALLOWED -> {
                return;
            }
            case OWN_ACCOUNT -> throw new AccessDeniedException(CANNOT_RESET_OWN_PASSWORD);
            case CLUB_LEAD_ROLE -> throw new AccessDeniedException(CHAIRMAN_CANNOT_RESET_CLUB_LEAD);
            default -> throw new AccessDeniedException("Bara admin och ordförande kan återställa lösenord.");
        }
    }

    /**
     * A coach is not a child on a team roster.
     * These three fields belong to a player, so they must not stay behind on a coach:
     * the shirt number is unique, the parent link would still point at a coach,
     * and team_id is the player roster (coaches use team_coaches, which is a later step).
     * The parent account itself is left as it is.
     */
    private void clearPlayerOnlyFields(AppUser user) {
        user.setParentId(null);
        user.setPlayerNumber(null);
        user.setTeamId(null);
    }

    private record SavedUser(AppUser user, String temporaryPassword) {
    }

    private record ParentLink(Long parentId, String temporaryPassword) {
    }
}
