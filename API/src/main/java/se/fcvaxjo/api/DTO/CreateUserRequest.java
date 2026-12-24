package se.fcvaxjo.api.DTO;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateUserRequest {
    private String name;

    /** Optional when role is PLAYER: a player without an email has no login. Required for other roles. */
    private String email;

    private String roleName;
    private Integer playerNumber;
    private String mobilePhoneNumber;

    /** Optional. Existing PARENT id when creating a PLAYER. Do not send with newParent. */
    private Long parentId;

    /** Optional. New PARENT details when creating a PLAYER. Do not send with parentId. */
    private NewParentRequest newParent;

    /** Required when role is PLAYER. Ignored for other roles. */
    private Long teamId;
}
