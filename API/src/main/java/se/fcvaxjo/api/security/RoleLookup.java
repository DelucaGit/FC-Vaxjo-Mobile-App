package se.fcvaxjo.api.security;

import java.util.Optional;

import org.springframework.stereotype.Component;

import se.fcvaxjo.api.exception.NotFoundException;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.ClubRole;
import se.fcvaxjo.api.model.Role;
import se.fcvaxjo.api.repository.RoleRepository;

@Component
public class RoleLookup {

    private final RoleRepository roleRepository;

    public RoleLookup(RoleRepository roleRepository) {
        this.roleRepository = roleRepository;
    }

    public ClubRole roleOf(AppUser user) {
        return ClubRole.fromName(roleNameOf(user));
    }

    public String roleNameOf(AppUser user) {
        return roleRepository.findById(user.getRoleId())
                .orElseThrow(() -> new NotFoundException("This role does not exist"))
                .getName();
    }

    public Optional<String> findRoleName(Long roleId) {
        if (roleId == null) {
            return Optional.empty();
        }
        return roleRepository.findById(roleId).map(Role::getName);
    }

    public Optional<ClubRole> findRole(Long roleId) {
        return findRoleName(roleId).map(ClubRole::fromName);
    }
}
