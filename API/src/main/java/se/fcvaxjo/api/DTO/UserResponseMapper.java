package se.fcvaxjo.api.DTO;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.security.RoleLookup;
import se.fcvaxjo.api.security.UserReadAccess;
import se.fcvaxjo.api.service.CreatedUserResult;
import se.fcvaxjo.api.service.UserService;

@Component
public class UserResponseMapper {

    private final UserService userService;
    private final UserReadAccess userReadAccess;
    private final RoleLookup roleLookup;

    public UserResponseMapper(UserService userService, UserReadAccess userReadAccess, RoleLookup roleLookup) {
        this.userService = userService;
        this.userReadAccess = userReadAccess;
        this.roleLookup = roleLookup;
    }

    public FetchUserResponse toResponse(AppUser user) {
        FetchUserResponse response = new FetchUserResponse();
        fillUserFields(response, user);
        return response;
    }

    public List<FetchUserResponse> toResponses(List<AppUser> users) {
        List<FetchUserResponse> responses = new ArrayList<>();
        for (AppUser user : users) {
            responses.add(toResponse(user));
        }
        return responses;
    }

    public CreateUserResponse toCreateResponse(CreatedUserResult created) {
        CreateUserResponse response = new CreateUserResponse();
        fillUserFields(response, created.getUser());
        response.setTemporaryPassword(created.getTemporaryPassword());
        response.setParentTemporaryPassword(created.getParentTemporaryPassword());
        return response;
    }

    private void fillUserFields(FetchUserResponse response, AppUser user) {
        response.setId(user.getId());
        response.setName(user.getName());
        response.setEmail(user.getEmail());
        response.setRoleName(roleLookup.roleNameOf(user));
        response.setPlayerNumber(user.getPlayerNumber());
        response.setMobilePhoneNumber(user.getMobilePhoneNumber());
        response.setParentId(user.getParentId());
        response.setParentName(userReadAccess.parentNameForCaller(user.getParentId()));
        response.setParentEmail(userReadAccess.parentEmailForCaller(user.getParentId()));
        response.setParentMobilePhoneNumber(userReadAccess.parentPhoneForCaller(user.getParentId()));
        response.setTeamId(user.getTeamId());
        response.setTeamName(userService.getTeamName(user.getTeamId()));
        response.setActive(user.isActive());
        response.setMemberSince(userReadAccess.memberSinceForCaller(user));
        response.setMemberUntil(userReadAccess.memberUntilForCaller(user));
    }
}
