package com.gym.gym_booking.service.impl;

import com.gym.gym_booking.dto.user.ChangePasswordRequestDTO;
import com.gym.gym_booking.dto.user.UpdateProfileRequestDTO;
import com.gym.gym_booking.dto.user.UserResponseDTO;
import com.gym.gym_booking.dto.user.UserStatusUpdateRequestDTO;
import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.mapper.UserMapper;
import com.gym.gym_booking.repository.UserRepository;
import com.gym.gym_booking.service.UserService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserServiceImpl(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    private User getCurrentUser() {

        Authentication authentication =
                SecurityContextHolder
                        .getContext()
                        .getAuthentication();

        String email = authentication.getName();

        return userRepository
                .findByEmail(email)
                .orElseThrow(() ->
                        new RuntimeException("User not found"));
    }

    @Override
    public UserResponseDTO getMyProfile() {

        User user = getCurrentUser();

        return UserMapper.toResponse(user);
    }

    @Override
    @Transactional
    public UserResponseDTO updateMyProfile(
            UpdateProfileRequestDTO request
    ) {

        User user = getCurrentUser();

        if (request.getPhone() != null && !request.getPhone().isBlank()) {
            if (!request.getPhone().equals(user.getPhone())
                    && userRepository.existsByPhone(request.getPhone())) {
                throw new RuntimeException("Phone already exists");
            }
            user.setPhone(request.getPhone());
        }

        if (request.getFullName() != null && !request.getFullName().isBlank()) {
            user.setFullName(request.getFullName());
        }

        if (request.getAddress() != null) {
            user.setAddress(request.getAddress());
        }

        if (request.getAvatarUrl() != null) {
            user.setAvatarUrl(request.getAvatarUrl());
        }

        User savedUser = userRepository.save(user);

        return UserMapper.toResponse(savedUser);
    }

    @Override
    @Transactional
    public void changePassword(
            ChangePasswordRequestDTO request
    ) {

        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        User user = userRepository.findByEmailForPasswordUpdate(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        // Check current password
        if (!passwordEncoder.matches(
                request.getCurrentPassword(),
                user.getPassword()
        )) {
            throw new RuntimeException(
                    "Current password is incorrect"
            );
        }

        // New password must be different
        // from current password
        if (passwordEncoder.matches(
                request.getNewPassword(),
                user.getPassword()
        )) {
            throw new RuntimeException(
                    "New password must be different from current password"
            );
        }

        // Check account status
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new RuntimeException(
                    "Locked account cannot change password"
            );
        }

        // Encode and save new password
        user.setPassword(
                passwordEncoder.encode(
                        request.getNewPassword()
                )
        );

        userRepository.save(user);
    }
    @Override
    public Page<UserResponseDTO> getUsers(
            UserRole role,
            UserStatus status,
            String keyword,
            Pageable pageable
    ) {

        if (keyword != null) {
            keyword = keyword.trim();

            if (keyword.isEmpty()) {
                keyword = null;
            }
        }

        return userRepository
                .searchUsers(
                        role,
                        status,
                        keyword,
                        pageable
                )
                .map(UserMapper::toResponse);
    }
    @Override
    @Transactional
    public UserResponseDTO updateUserStatus(
            Long userId,
            UserStatusUpdateRequestDTO request
    ) {

        User user = userRepository
                .findById(userId)
                .orElseThrow(() ->
                        new RuntimeException("User not found")
                );

        // Không cho Admin tự khóa chính mình
        User currentUser = getCurrentUser();

        if (currentUser.getId().equals(user.getId())) {
            throw new RuntimeException(
                    "You cannot change your own status"
            );
        }

        user.setStatus(request.getStatus());

        User savedUser = userRepository.save(user);

        return UserMapper.toResponse(savedUser);
    }
}
