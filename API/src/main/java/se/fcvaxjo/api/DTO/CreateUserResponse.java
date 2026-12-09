package se.fcvaxjo.api.DTO;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CreateUserResponse extends FetchUserResponse {
    private String temporaryPassword;
    private String parentTemporaryPassword;
}
