package se.fcvaxjo.api.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import se.fcvaxjo.api.DTO.ChangeRoleRequest;
import se.fcvaxjo.api.DTO.ChangeRoleResponse;
import se.fcvaxjo.api.DTO.CreateUserRequest;
import se.fcvaxjo.api.DTO.CreateUserResponse;
import se.fcvaxjo.api.DTO.FetchUserResponse;
import se.fcvaxjo.api.DTO.PasswordResetResponse;
import se.fcvaxjo.api.DTO.SearchUsersRequest;
import se.fcvaxjo.api.DTO.UpdatePlayerRequest;
import se.fcvaxjo.api.DTO.UserResponseMapper;
import se.fcvaxjo.api.exception.BadRequestException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.security.RoleLookup;
import se.fcvaxjo.api.security.UserReadAccess;
import se.fcvaxjo.api.service.CreatedUserResult;
import se.fcvaxjo.api.service.UserSearchService;
import se.fcvaxjo.api.service.UserService;

@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserService userService;
    private final UserSearchService userSearchService;
    private final UserReadAccess userReadAccess;
    private final UserResponseMapper userResponseMapper;
    private final RoleLookup roleLookup;

    public UserController(
            UserService userService,
            UserSearchService userSearchService,
            UserReadAccess userReadAccess,
            UserResponseMapper userResponseMapper,
            RoleLookup roleLookup) {
        this.userService = userService;
        this.userSearchService = userSearchService;
        this.userReadAccess = userReadAccess;
        this.userResponseMapper = userResponseMapper;
        this.roleLookup = roleLookup;
    }

    /**
     * The list includes every member's email and phone.
     * Same rule as {@code ClubRole.canReadEveryTeam()}: ADMIN and CHAIRMAN.
     * A coach does not get the whole club. They open one team they train.
     * Players and parents must not download other people's contact details.
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'CHAIRMAN')")
    public List<FetchUserResponse> getAllUsers() {
        return userResponseMapper.toResponses(userSearchService.getAllUsers());
    }

    /**
     * The old search was a GET with the value in the URL.
     * That search is gone. 405 tells the client to use POST.
     * Without this method, {@code GET /api/users/{id}} would try to read
     * the word "search" as an id and answer 400.
     */
    @GetMapping("/search")
    public ResponseEntity<Void> oldSearchIsGone() {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).build();
    }

    /**
     * Find users by name, shirt number, or phone.
     * The value is in the JSON body, not the URL, so an access log does not
     * store a name, a shirt number, or a phone (F1, ADR 0004).
     * Exactly one field must be set. Name returns a list. Shirt and phone
     * return one user. Players and parents are refused: a hit contains
     * other people's contact details.
     * GET on this URL answers 405 and does not search.
     */
    @PostMapping("/search")
    @PreAuthorize("hasAnyRole('ADMIN', 'CHAIRMAN', 'COACH')")
    public ResponseEntity<Object> search(@RequestBody SearchUsersRequest request) {
        boolean hasName = hasText(request == null ? null : request.getName());
        boolean hasShirt = request != null && request.getPlayerNumber() != null;
        boolean hasPhone = hasText(request == null ? null : request.getPhone());
        int filled = (hasName ? 1 : 0) + (hasShirt ? 1 : 0) + (hasPhone ? 1 : 0);
        if (filled != 1) {
            throw new BadRequestException("Sök på antingen namn, tröjnummer eller telefonnummer.");
        }
        if (hasName) {
            return ResponseEntity.ok(userResponseMapper.toResponses(userSearchService.searchByName(request.getName())));
        }
        if (hasShirt) {
            return ResponseEntity.ok(userResponseMapper.toResponse(userSearchService.searchByPlayerNumber(request.getPlayerNumber())));
        }
        return ResponseEntity.ok(userResponseMapper.toResponse(userSearchService.searchByMobilePhoneNumber(request.getPhone())));
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /**
     * ADMIN and CHAIRMAN may read any active user. A coach may read an active person
     * on a team they train, and their own id. A player or parent may read only their
     * own id, because the home screen loads their name from this URL.
     * ADMIN and CHAIRMAN get 404 "Användaren hittades inte." for a missing id and for an
     * inactive account (ADR 0004, S1-13). PLAYER, PARENT and COACH get 403 for
     * both, the same answer as a missing id (F3). Who may call stays in
     * {@code readActiveUser}.
     */
    @GetMapping("/{id}")
    public FetchUserResponse getUserById(@PathVariable Long id) {
        return userResponseMapper.toResponse(userReadAccess.readActiveUser(id));
    }

    /**
     * Chairman may create a player, a parent, or a coach.
     * The service still refuses ADMIN and CHAIRMAN as the new role.
     */
    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'CHAIRMAN', 'COACH')")
    public ResponseEntity<CreateUserResponse> createUser(@RequestBody CreateUserRequest request) {
        CreatedUserResult created = userService.createUser(
                request.getName(),
                request.getEmail(),
                request.getRoleName(),
                request.getPlayerNumber(),
                request.getMobilePhoneNumber(),
                request.getParentId(),
                request.getNewParent(),
                request.getTeamId());

        return ResponseEntity.status(HttpStatus.CREATED).body(userResponseMapper.toCreateResponse(created));
    }

    // CHAIRMAN may turn a player into a coach. The service still blocks ADMIN and CHAIRMAN as the new role.
    @PutMapping("/{id}/role")
    @PreAuthorize("hasAnyRole('ADMIN', 'CHAIRMAN')")
    public ChangeRoleResponse updateUserRole(
            @PathVariable Long id,
            @RequestBody ChangeRoleRequest request) {

        AppUser updatedUser = userService.changeUserRole(
                id,
                request.getRoleName());

        String roleName = roleLookup.roleNameOf(updatedUser);

        return new ChangeRoleResponse(
                updatedUser.getId(),
                roleName);

    }

    /**
     * Gives the user a new temporary password and logs out every old session.
     * The plain password is in this answer only. The service decides whose
     * password the caller may reset (not their own; CHAIRMAN not ADMIN or CHAIRMAN).
     */
    @PostMapping("/{id}/password-reset")
    @PreAuthorize("hasAnyRole('ADMIN', 'CHAIRMAN')")
    public PasswordResetResponse resetPassword(@PathVariable Long id) {
        String temporaryPassword = userService.resetPassword(id);
        return new PasswordResetResponse(id, temporaryPassword);
    }

    @PutMapping("/{id}/player")
    @PreAuthorize("hasAnyRole('ADMIN', 'CHAIRMAN', 'COACH')")
    public FetchUserResponse updatePlayer(
            @PathVariable Long id,
            @RequestBody UpdatePlayerRequest request) {
        AppUser updated = userService.updatePlayer(
                id,
                request.getName(),
                request.getEmail(),
                request.getMobilePhoneNumber(),
                request.getPlayerNumber(),
                request.getTeamId(),
                request.getParentId(),
                request.getParentName(),
                request.getParentEmail(),
                request.getParentMobilePhoneNumber());
        return userResponseMapper.toResponse(updated);
    }

    /** Soft-delete: sets active=false. Player disappears from team lists. */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'CHAIRMAN', 'COACH')")
    public ResponseEntity<Void> softDeletePlayer(@PathVariable Long id) {
        userService.softDeletePlayer(id);
        return ResponseEntity.noContent().build();
    }
}
