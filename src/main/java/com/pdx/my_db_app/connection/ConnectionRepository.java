package com.pdx.my_db_app.connection;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Repository
public class ConnectionRepository {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final ObjectMapper objectMapper;
    private final Path configDirectory;
    private final Path profilesFile;
    private final SecretKey key;

    public ConnectionRepository(@Value("${app.config-dir:}") String configuredDirectory) throws Exception {
        this.objectMapper = new ObjectMapper();
        this.configDirectory = resolveConfigDirectory(configuredDirectory);
        this.profilesFile = configDirectory.resolve("connections.json");
        Files.createDirectories(configDirectory);
        restrict(configDirectory, true);
        this.key = loadOrCreateKey();
    }

    public synchronized List<ConnectionProfile> list() {
        return readStored().stream().map(this::decrypt).toList();
    }

    public synchronized ConnectionProfile get(String id) {
        return list().stream().filter(profile -> profile.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("连接不存在"));
    }

    public synchronized ConnectionProfile save(ConnectionProfile input) {
        validate(input);
        String id = input.id() == null || input.id().isBlank() ? UUID.randomUUID().toString() : input.id();
        List<StoredProfile> profiles = new ArrayList<>(readStored());
        String password = input.password();
        if ((password == null || password.isBlank()) && input.id() != null) {
            password = get(input.id()).password();
        }
        ConnectionProfile normalized = new ConnectionProfile(id, input.name().trim(), input.host().trim(), input.port(),
                input.username().trim(), password == null ? "" : password, blankToNull(input.defaultDatabase()));
        profiles.removeIf(profile -> profile.id().equals(id));
        profiles.add(encrypt(normalized));
        writeStored(profiles);
        return normalized;
    }

    public synchronized void delete(String id) {
        List<StoredProfile> profiles = new ArrayList<>(readStored());
        if (!profiles.removeIf(profile -> profile.id().equals(id))) {
            throw new IllegalArgumentException("连接不存在");
        }
        writeStored(profiles);
    }

    public Path configDirectory() {
        return configDirectory;
    }

    private Path resolveConfigDirectory(String configuredDirectory) {
        if (configuredDirectory != null && !configuredDirectory.isBlank()) return Path.of(configuredDirectory);
        String override = System.getenv("MY_DB_APP_CONFIG_DIR");
        if (override != null && !override.isBlank()) return Path.of(override);
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            return Path.of(appData == null ? System.getProperty("user.home") : appData, "MyDbApp");
        }
        String xdg = System.getenv("XDG_CONFIG_HOME");
        return Path.of(xdg == null || xdg.isBlank() ? Path.of(System.getProperty("user.home"), ".config").toString() : xdg,
                "my-db-app");
    }

    private SecretKey loadOrCreateKey() throws Exception {
        Path keyFile = configDirectory.resolve("secret.key");
        if (Files.exists(keyFile)) {
            return new SecretKeySpec(Base64.getDecoder().decode(Files.readString(keyFile).trim()), "AES");
        }
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(256);
        SecretKey generated = generator.generateKey();
        Files.writeString(keyFile, Base64.getEncoder().encodeToString(generated.getEncoded()));
        restrict(keyFile, false);
        return generated;
    }

    private StoredProfile encrypt(ConnectionProfile profile) {
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] encrypted = cipher.doFinal(profile.password().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return new StoredProfile(profile.id(), profile.name(), profile.host(), profile.port(), profile.username(),
                    Base64.getEncoder().encodeToString(iv), Base64.getEncoder().encodeToString(encrypted), profile.defaultDatabase());
        } catch (Exception exception) {
            throw new IllegalStateException("连接密码加密失败", exception);
        }
    }

    private ConnectionProfile decrypt(StoredProfile profile) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Base64.getDecoder().decode(profile.iv())));
            String password = new String(cipher.doFinal(Base64.getDecoder().decode(profile.encryptedPassword())),
                    java.nio.charset.StandardCharsets.UTF_8);
            return new ConnectionProfile(profile.id(), profile.name(), profile.host(), profile.port(), profile.username(),
                    password, profile.defaultDatabase());
        } catch (Exception exception) {
            throw new IllegalStateException("连接密码解密失败", exception);
        }
    }

    private List<StoredProfile> readStored() {
        if (!Files.exists(profilesFile)) return List.of();
        try {
            return objectMapper.readValue(profilesFile.toFile(), new TypeReference<>() {});
        } catch (IOException exception) {
            throw new IllegalStateException("读取连接配置失败", exception);
        }
    }

    private void writeStored(List<StoredProfile> profiles) {
        try {
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(profilesFile.toFile(), profiles);
            restrict(profilesFile, false);
        } catch (IOException exception) {
            throw new IllegalStateException("保存连接配置失败", exception);
        }
    }

    private void validate(ConnectionProfile profile) {
        if (profile.name() == null || profile.name().isBlank()) throw new IllegalArgumentException("连接名称不能为空");
        if (profile.host() == null || profile.host().isBlank()) throw new IllegalArgumentException("主机不能为空");
        if (profile.port() < 1 || profile.port() > 65535) throw new IllegalArgumentException("端口无效");
        if (profile.username() == null || profile.username().isBlank()) throw new IllegalArgumentException("用户名不能为空");
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void restrict(Path path, boolean directory) {
        try {
            Set<PosixFilePermission> permissions = directory
                    ? Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE)
                    : Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
            Files.setPosixFilePermissions(path, permissions);
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows permissions are inherited from the user's AppData directory.
        }
    }

    private record StoredProfile(String id, String name, String host, int port, String username,
                                 String iv, String encryptedPassword, String defaultDatabase) {}
}
