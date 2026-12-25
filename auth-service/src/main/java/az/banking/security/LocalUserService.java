package az.banking.security;

import az.banking.audit.AuditAction;
import az.banking.audit.AuditLog;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
class LocalUserService implements UserDetailsService {
    private final AuditLog auditLog;
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    void registerUser(String username, String password) {
        UUID userId = UUID.randomUUID();
        try {
            jdbcTemplate.update("INSERT INTO local_users (id, username, password_hash) VALUES (?, ?, ?)",
                    userId, username, passwordEncoder.encode(password));
        } catch (DuplicateKeyException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username unavailable");
        }
        auditLog.authenticated("local:" + userId, AuditAction.REGISTER);
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        // Customer ownership is bound to this stable ID, even if the login changes.
        return jdbcTemplate.query("SELECT id, password_hash, role FROM local_users WHERE username = ?",
                (resultSet, rowNumber) -> User.withUsername("local:" + resultSet.getString("id"))
                        .password(resultSet.getString("password_hash")).roles(resultSet.getString("role")).build(),
                username).stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Unknown login"));
    }
}
