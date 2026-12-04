package cn.hanabi.account;

import com.google.gson.Gson;
import com.sun.jna.Platform;
import com.sun.jna.platform.win32.Crypt32Util;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Only the Microsoft refresh grant is persisted. Minecraft sessions live in memory. */
final class AccountStore {
    static final class Account {
        final String id, name, clientId, refreshToken, skinHash;

        private Account(String id, String name, String clientId, String refreshToken, String skinHash) {
            this.id = id;
            this.name = name;
            this.clientId = clientId;
            this.refreshToken = refreshToken;
            this.skinHash = skinHash;
        }

        static Account of(String id, String name, String clientId, String refreshToken) throws MicrosoftLogin.Failure {
            return of(id, name, clientId, refreshToken, null);
        }

        static Account of(String id, String name, String clientId, String refreshToken, String skinHash) throws MicrosoftLogin.Failure {
            if (id == null || !id.matches("(?i)[0-9a-f]{32}") || name == null || !name.matches("[A-Za-z0-9_]{1,16}")
                    || !validClient(clientId) || refreshToken == null || refreshToken.isEmpty())
                throw new MicrosoftLogin.Failure("response");
            return new Account(id.toLowerCase(Locale.ROOT), name, clientId, refreshToken,
                    skinHash != null && skinHash.matches("[a-f0-9]{32,64}") ? skinHash : null);
        }
    }

    static boolean validClient(String value) {
        if (value == null) return false;
        try {
            return UUID.fromString(value).toString().equalsIgnoreCase(value);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private final Path file;
    private final Gson gson = new Gson();

    AccountStore(Path directory) {
        file = directory.resolve("accounts.dat");
    }

    List<Account> load() throws IOException {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (NoSuchFileException missing) {
            return new ArrayList<>();
        }
        try {
            if (Platform.isWindows()) bytes = Crypt32Util.cryptUnprotectData(bytes);
            Account[] saved = gson.fromJson(new String(bytes, StandardCharsets.UTF_8), Account[].class);
            List<Account> accounts = new ArrayList<>();
            for (Account a : saved) accounts.add(Account.of(a.id, a.name, a.clientId, a.refreshToken, a.skinHash));
            return accounts;
        } catch (RuntimeException | LinkageError invalid) {
            throw new IOException("Unreadable account store");
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    /** Refresh/remove must still refer to the grant that was selected when the action began. */
    List<Account> update(Account expected, Account replacement) throws IOException {
        Files.createDirectories(file.getParent());
        Path lockFile = file.resolveSibling("accounts.lock");
        try (FileChannel channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock lock = channel.tryLock()) {
            if (lock == null) throw new IOException("Account store busy");
            List<Account> accounts = load();
            String id = expected != null ? expected.id : replacement.id;
            int index = 0;
            while (index < accounts.size() && !accounts.get(index).id.equals(id)) index++;
            if (expected != null && (index == accounts.size() || !expected.refreshToken.equals(accounts.get(index).refreshToken)))
                throw new IOException("Account list changed");
            if (replacement == null) accounts.remove(index);
            else if (index == accounts.size()) accounts.add(replacement);
            else accounts.set(index, replacement);
            write(accounts);
            return accounts;
        } catch (java.nio.channels.OverlappingFileLockException busy) {
            throw new IOException("Account store busy");
        }
    }

    private void write(List<Account> accounts) throws IOException {
        boolean windows = Platform.isWindows();
        byte[] bytes = gson.toJson(accounts).getBytes(StandardCharsets.UTF_8);
        try {
            byte[] data = windows ? Crypt32Util.cryptProtectData(bytes) : bytes;
            Path temporary = windows ? Files.createTempFile(file.getParent(), "accounts-", ".tmp")
                    : Files.createTempFile(file.getParent(), "accounts-", ".tmp",
                            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            try {
                Files.write(temporary, data);
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (RuntimeException | LinkageError failure) {
            throw new IOException("Cannot protect account store");
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }
}
