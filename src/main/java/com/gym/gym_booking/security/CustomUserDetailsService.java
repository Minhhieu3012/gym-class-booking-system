package com.gym.gym_booking.security;

import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.repository.UserRepository;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public CustomUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username)
            throws UsernameNotFoundException {

        User user = userRepository
                .findByPhoneOrEmail(username, username)
                .orElseThrow(() ->
                        new UsernameNotFoundException("User not found"));

        return new AccountDetails(user);
    }

    static final class AccountDetails extends org.springframework.security.core.userdetails.User {
        private final String passwordResetVersion;

        AccountDetails(User user) {
            super(user.getEmail(), user.getPassword(),
                    user.getStatus() != UserStatus.PENDING && user.getStatus() != UserStatus.REJECTED,
                    true, true, user.getStatus() != UserStatus.LOCKED,
                    AuthorityUtils.createAuthorityList("ROLE_" + user.getRole().name()));
            this.passwordResetVersion = user.getPasswordResetVersion();
        }

        String passwordResetVersion() {
            return passwordResetVersion;
        }
    }
}
