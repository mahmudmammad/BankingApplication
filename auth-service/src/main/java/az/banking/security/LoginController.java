package az.banking.security;

import az.banking.audit.AuditAction;
import az.banking.audit.AuditFailure;
import az.banking.audit.AuditLog;
import az.banking.security.dto.AccessTokenResponse;
import az.banking.security.dto.CredentialsRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
class LoginController {
    private final AuditLog auditLog;
    private final LocalUserService localUserService;
    private final AuthenticationManager authenticationManager;
    private final TokenService tokenService;

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @AuditFailure(AuditAction.REGISTER)
    void registerUser(@Valid @RequestBody CredentialsRequest credentialsRequest) {
        localUserService.registerUser(credentialsRequest.getUsername(), credentialsRequest.getPassword());
    }

    @PostMapping("/login")
    @AuditFailure(AuditAction.LOGIN)
    AccessTokenResponse loginUser(@Valid @RequestBody CredentialsRequest credentialsRequest) {
        var authenticationRequest = UsernamePasswordAuthenticationToken.unauthenticated(
                credentialsRequest.getUsername(), credentialsRequest.getPassword());
        try {
            var authentication = authenticationManager.authenticate(authenticationRequest);
            var accessToken = tokenService.generateAccessToken(authentication);
            auditLog.authenticated(authentication.getName(), AuditAction.LOGIN);
            return accessToken;
        } catch (AuthenticationException failure) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
    }
}
