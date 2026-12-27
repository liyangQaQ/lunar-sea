package com.lunarsea.account.service;

import com.lunarsea.account.dto.AuthResponse;
import com.lunarsea.account.dto.AvatarPresignRequest;
import com.lunarsea.account.dto.AvatarPresignResponse;
import com.lunarsea.account.dto.ChangePasswordRequest;
import com.lunarsea.account.dto.LoginRequest;
import com.lunarsea.account.dto.RegisterRequest;
import com.lunarsea.account.dto.UpdateAvatarRequest;
import com.lunarsea.account.dto.UpdateProfileRequest;
import com.lunarsea.account.dto.UserResponse;
import com.lunarsea.account.entity.User;
import com.lunarsea.account.entity.UserSession;
import com.lunarsea.account.repository.UserRepository;
import com.lunarsea.account.repository.UserSessionRepository;
import com.lunarsea.common.exception.BadRequestException;
import com.lunarsea.common.exception.ConflictException;
import com.lunarsea.common.exception.UnauthorizedException;
import com.lunarsea.common.storage.ObjectStorageService;
import com.lunarsea.common.storage.StorageUrlResolver;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@Transactional(readOnly = true)
public class AccountService {

    private static final Duration REMEMBER_ME_TTL = Duration.ofDays(30);
    private static final Duration SHORT_SESSION_TTL = Duration.ofHours(24);
    private static final int TOKEN_BYTES = 32;
    private static final int MAX_AVATAR_URL_LENGTH = 1_500_000;
    private static final int MAX_REMOTE_AVATAR_URL_LENGTH = 2048;
    private static final long MAX_AVATAR_OBJECT_BYTES = 5L * 1024 * 1024;
    private static final Duration AVATAR_PRESIGN_TTL = Duration.ofMinutes(5);
    private static final Set<String> MEDIA_TYPES = Set.of("movie", "novel", "anime", "tv");
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9_]{3,24}$");
    private static final Pattern AVATAR_COLOR_PATTERN = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final Pattern AVATAR_DATA_PATTERN =
            Pattern.compile("^data:image/(png|jpeg|jpg|webp);base64,[A-Za-z0-9+/=]+$");
    private static final List<String> BOOLEAN_PREFERENCES =
            List.of("weeklyDigest", "releaseAlerts", "reduceMotion", "diaryImportEnabled");

    private final UserRepository userRepository;
    private final UserSessionRepository sessionRepository;
    private final PasswordHasher passwordHasher;
    private final StorageUrlResolver storageUrlResolver;
    private final ObjectStorageService objectStorageService;
    private final SecureRandom random = new SecureRandom();
    private final String dummyPasswordHash;

    public AccountService(
            UserRepository userRepository,
            UserSessionRepository sessionRepository,
            PasswordHasher passwordHasher,
            StorageUrlResolver storageUrlResolver,
            ObjectStorageService objectStorageService
    ) {
        this.userRepository = userRepository;
        this.sessionRepository = sessionRepository;
        this.passwordHasher = passwordHasher;
        this.storageUrlResolver = storageUrlResolver;
        this.objectStorageService = objectStorageService;
        this.dummyPasswordHash = passwordHasher.hash("lunar-sea-timing-sentinel");
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        String username = normalizeUsername(request.username());
        String displayName = normalizeDisplayName(request.displayName());

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("这个邮箱已经注册过了");
        }
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new ConflictException("这个用户名已经被使用了");
        }

        User user = new User(email, username, displayName, passwordHasher.hash(request.password()));
        user.setBio("");
        user.setAvatarColor("#2c69e8");
        user.setPreferences(defaultPreferences());
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw new ConflictException("邮箱或用户名已被使用");
        }
        return createSession(user, true);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String identifier = normalizeIdentifier(request.identifier());
        User user = userRepository.findByEmailIgnoreCase(identifier)
                .or(() -> userRepository.findByUsernameIgnoreCase(identifier))
                .orElse(null);

        if (user == null) {
            passwordHasher.matches(request.password(), dummyPasswordHash);
            throw new UnauthorizedException("邮箱、用户名或密码不正确");
        }
        if (!passwordHasher.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("邮箱、用户名或密码不正确");
        }
        // Login is a natural moment to purge sessions that are already expired.
        sessionRepository.deleteExpired(Instant.now());
        return createSession(user, request.rememberMe());
    }

    public User authenticate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new UnauthorizedException("请先登录");
        }
        String tokenHash = hashToken(rawToken.trim());
        UserSession session = sessionRepository
                .findByTokenHashAndExpiresAtAfter(tokenHash, Instant.now())
                .orElseThrow(() -> new UnauthorizedException("登录已过期，请重新登录"));
        return userRepository.findById(session.getUserId())
                .orElseThrow(() -> new UnauthorizedException("账号不存在，请重新登录"));
    }

    @Transactional
    public void logout(String tokenHash) {
        sessionRepository.deleteByTokenHash(tokenHash);
    }

    public UserResponse toResponse(User user) {
        Map<String, Object> preferences = normalizePreferences(
                user.getPreferences() == null ? Map.of() : user.getPreferences());
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getUsername(),
                user.getDisplayName(),
                user.getBio(),
                storageUrlResolver.resolvePublicUrl(user.getAvatarKey(), user.getAvatarUrl()),
                user.getAvatarColor(),
                preferences,
                user.getRole(),
                user.getCreatedAt()
        );
    }

    @Transactional
    public UserResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = requireUser(userId);
        String username = normalizeUsername(request.username());
        if (!user.getUsername().equalsIgnoreCase(username)) {
            if (userRepository.existsByUsernameIgnoreCase(username)) {
                throw new ConflictException("这个用户名已经被使用了");
            }
        }

        String previousAvatarKey = user.getAvatarKey();
        String existingResolvedAvatar = previousAvatarKey != null
                ? storageUrlResolver.resolvePublicUrl(previousAvatarKey, null)
                : null;
        String requestedAvatarUrl = request.avatarUrl() == null ? null : request.avatarUrl().trim();
        boolean keepingCloudAvatar = previousAvatarKey != null
                && existingResolvedAvatar != null
                && existingResolvedAvatar.equals(requestedAvatarUrl);

        user.setDisplayName(normalizeDisplayName(request.displayName()));
        user.setUsername(username);
        user.setBio(request.bio() == null ? "" : request.bio().trim());
        if (!keepingCloudAvatar) {
            user.setAvatarUrl(normalizeAvatarUrl(request.avatarUrl()));
            user.setAvatarKey(null);
        }
        user.setAvatarColor(normalizeAvatarColor(request.avatarColor()));
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw new ConflictException("这个用户名已经被使用了");
        }
        if (!keepingCloudAvatar && previousAvatarKey != null && objectStorageService.isCloudEnabled()) {
            objectStorageService.deleteObject(previousAvatarKey);
        }
        return toResponse(user);
    }

    public AvatarPresignResponse presignAvatarUpload(Long userId, AvatarPresignRequest request) {
        requireUser(userId);
        String contentType = normalizeAvatarContentType(request.contentType());
        if (request.fileSize() <= 0 || request.fileSize() > MAX_AVATAR_OBJECT_BYTES) {
            throw new BadRequestException("头像图片不能超过 5MB");
        }
        if (!objectStorageService.isCloudEnabled()) {
            return new AvatarPresignResponse(false, null, null, null, contentType, null);
        }
        String extension = switch (contentType) {
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> "jpg";
        };
        String objectKey = "avatars/u" + userId + "/"
                + UUID.randomUUID().toString().replace("-", "") + "." + extension;
        ObjectStorageService.PresignedUpload presigned = objectStorageService.createPresignedPut(
                objectKey, contentType, AVATAR_PRESIGN_TTL);
        String publicUrl = storageUrlResolver.resolvePublicUrl(presigned.objectKey(), null);
        return new AvatarPresignResponse(
                true,
                presigned.uploadUrl(),
                presigned.objectKey(),
                publicUrl,
                presigned.contentType(),
                presigned.expiresAt()
        );
    }

    @Transactional
    public UserResponse updateAvatar(Long userId, UpdateAvatarRequest request) {
        User user = requireUser(userId);
        String previousAvatarKey = user.getAvatarKey();
        String requestedKey = request.avatarKey() == null ? "" : request.avatarKey().trim();

        if (!requestedKey.isEmpty()) {
            String normalizedKey = normalizeAvatarKey(userId, requestedKey);
            if (objectStorageService.isCloudEnabled()) {
                ObjectStorageService.StoredObjectInfo info = objectStorageService.headObject(normalizedKey)
                        .orElseThrow(() -> new BadRequestException("头像上传尚未完成，请重试"));
                if (info.contentLength() <= 0 || info.contentLength() > MAX_AVATAR_OBJECT_BYTES) {
                    throw new BadRequestException("头像图片过大，请重新上传");
                }
            }
            user.setAvatarKey(normalizedKey);
            user.setAvatarUrl(null);
        } else {
            String existingResolvedAvatar = previousAvatarKey != null
                    ? storageUrlResolver.resolvePublicUrl(previousAvatarKey, null)
                    : null;
            String requestedAvatarUrl = request.avatarUrl() == null ? null : request.avatarUrl().trim();
            boolean keepingCloudAvatar = previousAvatarKey != null
                    && existingResolvedAvatar != null
                    && existingResolvedAvatar.equals(requestedAvatarUrl);
            if (!keepingCloudAvatar) {
                user.setAvatarUrl(normalizeAvatarUrl(request.avatarUrl()));
                user.setAvatarKey(null);
            }
        }
        user.setAvatarColor(normalizeAvatarColor(request.avatarColor()));
        userRepository.saveAndFlush(user);

        if (previousAvatarKey != null
                && !previousAvatarKey.equals(user.getAvatarKey())
                && objectStorageService.isCloudEnabled()) {
            objectStorageService.deleteObject(previousAvatarKey);
        }
        return toResponse(user);
    }

    @Transactional
    public UserResponse updatePreferences(Long userId, Map<String, Object> rawPreferences) {
        User user = requireUser(userId);
        user.setPreferences(normalizePreferences(rawPreferences));
        userRepository.save(user);
        return toResponse(user);
    }

    @Transactional
    public void changePassword(Long userId, String currentTokenHash, ChangePasswordRequest request) {
        User user = requireUser(userId);
        if (!passwordHasher.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("当前密码不正确");
        }
        if (passwordHasher.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BadRequestException("新密码不能与当前密码相同");
        }
        user.setPasswordHash(passwordHasher.hash(request.newPassword()));
        userRepository.save(user);
        sessionRepository.deleteByUserIdAndTokenHashNot(userId, currentTokenHash);
    }

    public String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private AuthResponse createSession(User user, boolean rememberMe) {
        byte[] tokenBytes = new byte[TOKEN_BYTES];
        random.nextBytes(tokenBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
        Instant expiresAt = Instant.now().plus(rememberMe ? REMEMBER_ME_TTL : SHORT_SESSION_TTL);
        sessionRepository.save(new UserSession(hashToken(token), user.getId(), expiresAt));
        return new AuthResponse(token, expiresAt, toResponse(user));
    }

    private User requireUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("账号不存在，请重新登录"));
    }

    private String normalizeEmail(String raw) {
        String email = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (email.isEmpty() || email.length() > 254) {
            throw new BadRequestException("邮箱格式不正确");
        }
        return email;
    }

    private String normalizeIdentifier(String raw) {
        String identifier = raw == null ? "" : raw.trim();
        if (identifier.isEmpty() || identifier.length() > 254) {
            throw new BadRequestException("请输入正确的邮箱或用户名");
        }
        return identifier;
    }

    private String normalizeUsername(String raw) {
        String username = raw == null ? "" : raw.trim();
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw new BadRequestException("用户名需为 3–24 位字母、数字或下划线");
        }
        return username;
    }

    private String normalizeDisplayName(String raw) {
        String displayName = raw == null ? "" : raw.trim();
        if (displayName.length() < 2 || displayName.length() > 30) {
            throw new BadRequestException("昵称长度需在 2–30 个字符之间");
        }
        return displayName;
    }

    private String normalizeAvatarColor(String raw) {
        String color = raw == null ? "" : raw.trim();
        if (!AVATAR_COLOR_PATTERN.matcher(color).matches()) {
            throw new BadRequestException("头像颜色格式不正确");
        }
        return color.toLowerCase(Locale.ROOT);
    }

    private String normalizeAvatarContentType(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "image/jpeg", "image/jpg" -> "image/jpeg";
            case "image/png" -> "image/png";
            case "image/webp" -> "image/webp";
            default -> throw new BadRequestException("请选择 JPG、PNG 或 WebP 图片");
        };
    }

    private String normalizeAvatarKey(Long userId, String raw) {
        String key = raw.trim().replace('\\', '/');
        while (key.startsWith("/")) {
            key = key.substring(1);
        }
        Pattern userKeyPattern = Pattern.compile("^avatars/u" + userId + "/[a-f0-9]{16,32}\\.(jpg|png|webp)$");
        if (!userKeyPattern.matcher(key).matches()) {
            throw new BadRequestException("头像对象路径无效");
        }
        return key;
    }

    private String normalizeAvatarUrl(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > MAX_AVATAR_URL_LENGTH) {
            throw new BadRequestException("头像图片过大，请重新上传");
        }
        if (AVATAR_DATA_PATTERN.matcher(value).matches()) {
            return value;
        }
        if (value.startsWith("https://") && value.length() <= MAX_REMOTE_AVATAR_URL_LENGTH) {
            try {
                URI uri = URI.create(value);
                if ("https".equalsIgnoreCase(uri.getScheme())
                        && uri.getHost() != null && !uri.getHost().isBlank()
                        && uri.getUserInfo() == null) {
                    return value;
                }
            } catch (IllegalArgumentException ignored) {
                // Fall through to validation error.
            }
        }
        throw new BadRequestException("头像必须是上传的图片或 https 地址");
    }

    private Map<String, Object> defaultPreferences() {
        Map<String, Object> preferences = new LinkedHashMap<>();
        preferences.put("favoriteTypes", new ArrayList<>());
        preferences.put("weeklyDigest", true);
        preferences.put("releaseAlerts", true);
        preferences.put("reduceMotion", false);
        preferences.put("diaryImportEnabled", false);
        return preferences;
    }

    private Map<String, Object> normalizePreferences(Map<String, Object> raw) {
        if (raw == null) {
            throw new BadRequestException("偏好设置不能为空");
        }
        Map<String, Object> preferences = defaultPreferences();

        Object types = raw.get("favoriteTypes");
        if (types != null) {
            if (!(types instanceof Collection<?> collection)) {
                throw new BadRequestException("favoriteTypes 必须是数组");
            }
            if (collection.size() > MEDIA_TYPES.size() * 4) {
                throw new BadRequestException("favoriteTypes 数量过多");
            }
            LinkedHashSet<String> normalizedTypes = new LinkedHashSet<>();
            for (Object item : collection) {
                if (!(item instanceof String value) || !MEDIA_TYPES.contains(value)) {
                    throw new BadRequestException("包含不支持的内容类型");
                }
                normalizedTypes.add(value);
            }
            preferences.put("favoriteTypes", new ArrayList<>(normalizedTypes));
        }

        for (String key : BOOLEAN_PREFERENCES) {
            if (raw.containsKey(key)) {
                Object value = raw.get(key);
                if (!(value instanceof Boolean flag)) {
                    throw new BadRequestException(key + " 必须是布尔值");
                }
                preferences.put(key, flag);
            }
        }
        return preferences;
    }
}
