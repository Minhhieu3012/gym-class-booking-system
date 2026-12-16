package com.gym.gym_booking;

import com.gym.gym_booking.config.NotificationDataInitializer;
import com.gym.gym_booking.config.WebSocketConfig;
import com.gym.gym_booking.dto.auth.LoginRequestDTO;
import com.gym.gym_booking.dto.chat.SendMessagePayloadDTO;
import com.gym.gym_booking.entity.ChatMessage;
import com.gym.gym_booking.entity.MemberPackage;
import com.gym.gym_booking.entity.Package;
import com.gym.gym_booking.entity.Transaction;
import com.gym.gym_booking.entity.User;
import com.gym.gym_booking.enums.TransactionStatus;
import com.gym.gym_booking.enums.UserRole;
import com.gym.gym_booking.enums.UserStatus;
import com.gym.gym_booking.repository.ChatMessageRepository;
import com.gym.gym_booking.repository.ClassBookingRepository;
import com.gym.gym_booking.repository.MemberPackageRepository;
import com.gym.gym_booking.repository.PTBookingRepository;
import com.gym.gym_booking.repository.PackageRepository;
import com.gym.gym_booking.repository.TrainerProfileRepository;
import com.gym.gym_booking.repository.TransactionRepository;
import com.gym.gym_booking.repository.UserRepository;
import com.gym.gym_booking.security.JwtService;
import com.gym.gym_booking.service.impl.AuthServiceImpl;
import com.gym.gym_booking.service.impl.ChatServiceImpl;
import com.gym.gym_booking.service.impl.PaymentServiceImpl;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.StompWebSocketEndpointRegistration;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class MustFixHardeningTests {

    @Test
    void mockPaymentUsesPessimisticWriteLockOnTransaction() throws Exception {
        Method lockMethod = TransactionRepository.class.getMethod("findByIdForUpdate", Long.class);
        Lock lockAnnotation = lockMethod.getAnnotation(Lock.class);
        assertThat(lockAnnotation).isNotNull();
        assertThat(lockAnnotation.value()).isEqualTo(LockModeType.PESSIMISTIC_WRITE);

        User member = user(1L, "member@example.test", UserRole.MEMBER);
        Package pkg = new Package();
        pkg.setId(10L);
        pkg.setName("Gold");
        pkg.setPrice(BigDecimal.valueOf(500_000));
        pkg.setDurationDays(30);
        pkg.setSessionCount(10);

        Transaction tx = new Transaction();
        tx.setId(99L);
        tx.setStatus(TransactionStatus.PENDING);
        tx.setMember(member);
        tx.setPackageEntity(pkg);

        AtomicBoolean lockedReadCalled = new AtomicBoolean(false);
        TransactionRepository txRepo = proxy(TransactionRepository.class, (method, args) -> switch (method.getName()) {
            case "findByIdForUpdate" -> {
                lockedReadCalled.set(true);
                yield Optional.of(tx);
            }
            case "findById" -> throw new AssertionError("mockPayment must use findByIdForUpdate, not findById");
            case "save" -> args[0];
            default -> null;
        });

        MemberPackageRepository mpRepo = proxy(MemberPackageRepository.class, (method, args) -> {
            if ("save".equals(method.getName())) {
                MemberPackage saved = (MemberPackage) args[0];
                saved.setId(55L);
                return saved;
            }
            return null;
        });

        PaymentServiceImpl service = new PaymentServiceImpl(
                txRepo,
                proxy(PackageRepository.class, (m, a) -> null),
                mpRepo,
                proxy(UserRepository.class, (m, a) -> null)
        );

        var response = service.mockPayment(99L, TransactionStatus.SUCCESS);

        assertThat(lockedReadCalled).isTrue();
        assertThat(response.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(response.getMemberPackageId()).isEqualTo(55L);
    }

    @Test
    void chatSendMessageDefersWebSocketDispatchUntilAfterTransactionCommit() {
        User admin = user(1L, "admin@example.test", UserRole.ADMIN);
        User member = user(2L, "member@example.test", UserRole.MEMBER);

        UserRepository userRepo = proxy(UserRepository.class, (method, args) ->
                "findById".equals(method.getName()) && Long.valueOf(2L).equals(args[0])
                        ? Optional.of(member)
                        : Optional.empty());

        ChatMessageRepository chatRepo = proxy(ChatMessageRepository.class, (method, args) -> {
            if ("save".equals(method.getName())) {
                ChatMessage msg = (ChatMessage) args[0];
                msg.setId(123L);
                return msg;
            }
            return null;
        });

        List<String> dispatchedDestinations = new ArrayList<>();
        SimpMessagingTemplate messagingTemplate = new SimpMessagingTemplate(new MessageChannel() {
            @Override
            public boolean send(Message<?> message, long timeout) {
                return true;
            }
        }) {
            @Override
            public void convertAndSendToUser(String user, String destination, Object payload) {
                dispatchedDestinations.add(user + ":" + destination);
            }
        };

        ChatServiceImpl chatService = new ChatServiceImpl(
                chatRepo,
                proxy(ClassBookingRepository.class, (m, a) -> false),
                proxy(PTBookingRepository.class, (m, a) -> false),
                userRepo,
                messagingTemplate
        );

        SendMessagePayloadDTO payload = new SendMessagePayloadDTO();
        payload.setReceiverId(2L);
        payload.setContent("Hello after commit");

        TransactionSynchronizationManager.initSynchronization();
        try {
            chatService.sendMessage(admin, payload);

            // Must NOT send before commit
            assertThat(dispatchedDestinations).isEmpty();

            // Simulate commit
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }

            assertThat(dispatchedDestinations).containsExactly(
                    "member@example.test:/queue/messages",
                    "admin@example.test:/queue/messages",
                    "admin@example.test:/queue/ack"
            );
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void webSocketConfigUsesExplicitAllowedOriginsInsteadOfWildcard() {
        List<String> configuredOrigins = new ArrayList<>();
        AtomicBoolean wildcardUsed = new AtomicBoolean(false);

        StompWebSocketEndpointRegistration registration = proxy(StompWebSocketEndpointRegistration.class, (method, args) -> {
            if ("setAllowedOrigins".equals(method.getName())) {
                configuredOrigins.addAll(List.of((String[]) args[0]));
            } else if ("setAllowedOriginPatterns".equals(method.getName())) {
                wildcardUsed.set(true);
            }
            return null;
        });

        StompEndpointRegistry registry = proxy(StompEndpointRegistry.class, (method, args) ->
                "addEndpoint".equals(method.getName()) ? registration : null);

        WebSocketConfig config = new WebSocketConfig(
                null, null, List.of("http://localhost:5173", "http://localhost:5174"));
        config.registerStompEndpoints(registry);

        assertThat(wildcardUsed).isFalse();
        assertThat(configuredOrigins).containsExactly("http://localhost:5173", "http://localhost:5174");
    }

    @Test
    void loginReturnsExpiresInDerivedFromJwtConfiguration() {
        JwtService jwtService = new JwtService("integration-test-signing-key-no-production-use", 604_800_000L);
        assertThat(jwtService.getAccessExpirationSeconds()).isEqualTo(604_800L);

        User member = user(7L, "member@example.test", UserRole.MEMBER);
        UserRepository userRepo = proxy(UserRepository.class, (method, args) ->
                "findByPhoneOrEmail".equals(method.getName()) ? Optional.of(member) : Optional.empty());

        var principal = new org.springframework.security.core.userdetails.User(
                member.getEmail(), "encoded", AuthorityUtils.createAuthorityList("ROLE_MEMBER"));

        AuthServiceImpl authService = new AuthServiceImpl(
                userRepo,
                proxy(TrainerProfileRepository.class, (m, a) -> null),
                proxy(PasswordEncoder.class, (m, a) -> "encoded"),
                authentication -> UsernamePasswordAuthenticationToken.authenticated(
                        principal, null, principal.getAuthorities()),
                jwtService
        );

        LoginRequestDTO request = new LoginRequestDTO();
        request.setUsername("member@example.test");
        request.setPassword("Secret!123");

        var response = authService.login(request);

        assertThat(response.getExpiresIn()).isEqualTo(604_800L);
        assertThat(response.getAccessToken()).isNotBlank();
    }

    @Test
    void notificationDataInitializerIsRestrictedToDemoProfile() {
        Profile profile = NotificationDataInitializer.class.getAnnotation(Profile.class);
        assertThat(profile).isNotNull();
        assertThat(profile.value()).containsExactly("demo");
    }

    @Test
    void adminGetConversationsUsesBatchedQueriesInsteadOfPerPartnerNPlusOne() {
        User admin = user(1L, "admin@example.test", UserRole.ADMIN);
        User memberA = user(2L, "a@example.test", UserRole.MEMBER);
        User memberB = user(3L, "b@example.test", UserRole.MEMBER);

        UserRepository userRepo = proxy(UserRepository.class, (method, args) ->
                "findAll".equals(method.getName()) ? List.of(admin, memberA, memberB) : null);

        ChatMessage latestWithA = new ChatMessage();
        latestWithA.setId(10L);
        latestWithA.setSender(memberA);
        latestWithA.setReceiver(admin);
        latestWithA.setContent("Latest from A");
        latestWithA.setSentAt(java.time.LocalDateTime.of(2026, 12, 16, 10, 0));

        ChatMessage latestWithB = new ChatMessage();
        latestWithB.setId(11L);
        latestWithB.setSender(admin);
        latestWithB.setReceiver(memberB);
        latestWithB.setContent("Latest to B");
        latestWithB.setSentAt(java.time.LocalDateTime.of(2026, 12, 16, 12, 0));

        java.util.concurrent.atomic.AtomicInteger batchLatestCalls = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger batchUnreadCalls = new java.util.concurrent.atomic.AtomicInteger();

        ChatMessageRepository chatRepo = proxy(ChatMessageRepository.class, (method, args) -> switch (method.getName()) {
            case "findLatestMessagesForPartners" -> {
                batchLatestCalls.incrementAndGet();
                yield List.of(latestWithA, latestWithB);
            }
            case "countUnreadBySenderIds" -> {
                batchUnreadCalls.incrementAndGet();
                yield List.<Object[]>of(new Object[]{2L, 3L});
            }
            case "findLatestMessageBetweenUsers", "countBySenderIdAndReceiverIdAndReadAtIsNull" ->
                    throw new AssertionError("N+1 per-partner query must not be called: " + method.getName());
            default -> null;
        });

        ChatServiceImpl chatService = new ChatServiceImpl(
                chatRepo,
                proxy(ClassBookingRepository.class, (m, a) -> List.of()),
                proxy(PTBookingRepository.class, (m, a) -> List.of()),
                userRepo,
                new SimpMessagingTemplate((message, timeout) -> true)
        );

        var conversations = chatService.getConversations(admin);

        assertThat(batchLatestCalls.get()).isEqualTo(1);
        assertThat(batchUnreadCalls.get()).isEqualTo(1);
        assertThat(conversations).hasSize(2);
        assertThat(conversations.get(0).getUserId()).isEqualTo(3L);
        assertThat(conversations.get(0).getLastMessage()).isEqualTo("Latest to B");
        assertThat(conversations.get(0).getUnreadCount()).isZero();
        assertThat(conversations.get(1).getUserId()).isEqualTo(2L);
        assertThat(conversations.get(1).getLastMessage()).isEqualTo("Latest from A");
        assertThat(conversations.get(1).getUnreadCount()).isEqualTo(3);
    }

    private static User user(Long id, String email, UserRole role) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setFullName("Test User");
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        return u;
    }

    @FunctionalInterface
    private interface MethodStub {
        Object invoke(Method method, Object[] args) throws Throwable;
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, MethodStub stub) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "toString" -> type.getSimpleName() + "Stub";
                    case "hashCode" -> System.identityHashCode(p);
                    case "equals" -> p == args[0];
                    default -> null;
                };
            }
            Object result = stub.invoke(method, args);
            return result == null && method.getReturnType().isInstance(p) ? p : result;
        });
    }
}
