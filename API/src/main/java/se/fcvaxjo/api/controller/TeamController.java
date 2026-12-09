package se.fcvaxjo.api.controller;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import se.fcvaxjo.api.DTO.AddCoachRequest;
import se.fcvaxjo.api.DTO.CreateTeamRequest;
import se.fcvaxjo.api.DTO.FetchUserResponse;
import se.fcvaxjo.api.DTO.TeamResponse;
import se.fcvaxjo.api.DTO.UserResponseMapper;
import se.fcvaxjo.api.model.AppUser;
import se.fcvaxjo.api.model.Team;
import se.fcvaxjo.api.model.TeamCoach;
import se.fcvaxjo.api.service.TeamService;
import se.fcvaxjo.api.service.UserService;

@RestController
@RequestMapping("/api/teams")
public class TeamController {

    private final TeamService teamService;
    private final UserService userService;
    private final UserResponseMapper userResponseMapper;

    public TeamController(TeamService teamService, UserService userService, UserResponseMapper userResponseMapper) {
        this.teamService = teamService;
        this.userService = userService;
        this.userResponseMapper = userResponseMapper;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'CHAIRMAN')")
    public ResponseEntity<TeamResponse> createTeam(@RequestBody CreateTeamRequest request) {
        Team team = teamService.createTeam(request.getName());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new TeamResponse(team.getId(), team.getName()));
    }

    @GetMapping
    public List<TeamResponse> getAllTeams() {
        List<TeamResponse> responses = new ArrayList<>();
        for (Team team : teamService.getAllTeams()) {
            responses.add(new TeamResponse(team.getId(), team.getName()));
        }
        return responses;
    }

    @GetMapping("/{id}")
    public TeamResponse getTeamById(@PathVariable Long id) {
        Team team = teamService.getTeamById(id);
        return new TeamResponse(team.getId(), team.getName());
    }

    @PostMapping("/{id}/coaches")
    @PreAuthorize("hasAnyRole('ADMIN', 'CHAIRMAN')")
    public ResponseEntity<FetchUserResponse> addCoach(
            @PathVariable Long id,
            @RequestBody AddCoachRequest request) {
        TeamCoach link = teamService.addCoach(id, request.getUserId());
        AppUser coach = userService.getUserById(link.getUserId());
        return ResponseEntity.status(HttpStatus.CREATED).body(userResponseMapper.toResponse(coach));
    }

    /**
     * Coach email and phone. A player must not collect the staff contact list here.
     * ADMIN and CHAIRMAN may read every team. A coach may read only a team they train.
     * The team check lives in the service, on the same team_coaches row as player writes.
     */
    @GetMapping("/{id}/coaches")
    @PreAuthorize("hasAnyRole('ADMIN', 'CHAIRMAN', 'COACH')")
    public List<FetchUserResponse> listCoaches(@PathVariable Long id) {
        return userResponseMapper.toResponses(teamService.listCoaches(id));
    }

    /**
     * Each player, plus the parent's name, email and phone.
     * That parent phone is why a child must not call this for any team.
     * ADMIN and CHAIRMAN may, including teams they are not linked to.
     * A coach may read only a team they train.
     */
    @GetMapping("/{id}/players")
    @PreAuthorize("hasAnyRole('ADMIN', 'CHAIRMAN', 'COACH')")
    public List<FetchUserResponse> listPlayers(@PathVariable Long id) {
        return userResponseMapper.toResponses(teamService.listPlayers(id));
    }

    // Same rule as addCoach: only ADMIN and CHAIRMAN, and they may do it on any team.
    @DeleteMapping("/{id}/coaches/{userId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'CHAIRMAN')")
    public ResponseEntity<Void> removeCoach(
            @PathVariable Long id,
            @PathVariable Long userId) {
        teamService.removeCoach(id, userId);
        return ResponseEntity.noContent().build();
    }
}
