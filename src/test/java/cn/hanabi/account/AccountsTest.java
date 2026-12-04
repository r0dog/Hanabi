package cn.hanabi.account;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.jna.Platform;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class AccountsTest {
    private static final String CLIENT = "00000000-0000-4000-8000-000000000001";
    private static final String ID = "12345678123456781234567812345678";
    private static final String OTHER = "23456781234567812345678123456781";
    private static final String XBOX = "{'Token':'ticket','DisplayClaims':{'xui':[{'uhs':'player-hash'}]}}";

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private AccountStore.Account account(String id, String name, String refresh) throws IOException {
        return AccountStore.Account.of(id, name, CLIENT, refresh);
    }

    private static MicrosoftLogin.Reply reply(int code, String json) {
        return new MicrosoftLogin.Reply(code, new JsonParser().parse(json).getAsJsonObject());
    }

    private static final class Services implements MicrosoftLogin.Transport {
        String profile = ID;
        String skinUrl = "https://textures.minecraft.net/texture/" + ID;
        String entitlement = "game_minecraft";
        boolean pending;
        boolean refuseRefresh;
        int profilesFetched;

        @Override
        public MicrosoftLogin.Reply request(String url, String type, String body, String bearer) {
            if (url.endsWith("/devicecode")) {
                assertTrue(body.contains("client_id=" + CLIENT));
                assertTrue(body.contains("scope=XboxLive.SignIn+XboxLive.offline_access"));
                return reply(200, "{'device_code':'private-device','user_code':'display-code',"
                        + "'verification_uri':'https://microsoft.com/devicelogin','expires_in':300,'interval':1}");
            }
            if (url.endsWith("/token")) {
                if (body.contains("grant_type=refresh_token")) {
                    assertTrue(body.contains("refresh_token=grant%2B%26"));
                    if (refuseRefresh) return reply(400, "{'error':'invalid_grant'}");
                } else {
                    assertTrue(body.contains("device_code=private-device"));
                    if (pending) {
                        pending = false;
                        return reply(400, "{'error':'authorization_pending'}");
                    }
                }
                return reply(200, "{'access_token':'msa-access','refresh_token':'new-grant'}");
            }
            if (url.contains("user.auth.xboxlive.com")) {
                JsonObject props = new JsonParser().parse(body).getAsJsonObject().getAsJsonObject("Properties");
                assertEquals("d=msa-access", props.get("RpsTicket").getAsString());
                return reply(200, XBOX);
            }
            if (url.contains("xsts.auth.xboxlive.com")) {
                assertTrue(body.contains("rp://api.minecraftservices.com/"));
                assertTrue(body.contains("ticket"));
                return reply(200, XBOX);
            }
            if (url.endsWith("/launcher/login")) {
                JsonObject json = new JsonParser().parse(body).getAsJsonObject();
                assertEquals("XBL3.0 x=player-hash;ticket", json.get("xtoken").getAsString());
                return reply(200, "{'access_token':'game-access'}");
            }
            assertEquals("game-access", bearer);
            if (url.contains("/entitlements/license?requestId="))
                return reply(200, "{'items':[{'name':'" + entitlement + "'}]}");
            assertTrue(url.endsWith("/minecraft/profile"));
            profilesFetched++;
            return reply(200, "{'id':'" + profile + "','name':'PlayerOne','skins':[{'state':'ACTIVE','url':'" + skinUrl + "'}]}");
        }
    }

    @Test public void newAccountUsesPrismByDefaultAndHonorsExplicitConfiguration() throws Exception {
        assertEquals("c36a9fb6-4f2a-41ff-90bd-ae7cc92031eb", MicrosoftLogin.clientForNewAccount(null));
        assertEquals(MicrosoftLogin.PRISM_CLIENT_ID, MicrosoftLogin.clientForNewAccount("   "));
        assertEquals(CLIENT, MicrosoftLogin.clientForNewAccount(" " + CLIENT + " "));
        assertEquals("appConfig", assertThrows(MicrosoftLogin.Failure.class,
                () -> MicrosoftLogin.clientForNewAccount("broken")).key);
    }

    @Test public void deviceCodeToPlayableSession() throws Exception {
        Services services = new Services();
        services.pending = true;
        AtomicReference<MicrosoftLogin.Challenge> shown = new AtomicReference<>();
        MicrosoftLogin.Result result = new MicrosoftLogin(services).signIn(CLIENT, shown::set);
        assertEquals("display-code", shown.get().code);
        assertEquals("https://microsoft.com/devicelogin", shown.get().url);
        assertEquals(ID, result.session.getPlayerID());
        assertEquals("PlayerOne", result.session.getUsername());
        assertEquals(ID, result.account.skinHash);
        assertEquals("game-access", result.session.getToken());
        assertEquals("new-grant", result.account.refreshToken);
    }

    @Test public void refreshRotatesGrantAndChecksIdentity() throws Exception {
        Services services = new Services();
        MicrosoftLogin login = new MicrosoftLogin(services);
        AccountStore.Account old = account(ID, "OldName", "grant+&");
        MicrosoftLogin.Result result = login.refresh(old);
        assertEquals("new-grant", result.account.refreshToken);
        assertEquals("PlayerOne", result.account.name);
        services.skinUrl = "https://example.org/texture/" + ID;
        assertNull(login.refresh(old).account.skinHash);
        services.profile = OTHER;
        assertEquals("identity", assertThrows(MicrosoftLogin.Failure.class, () -> login.refresh(old)).key);
        services.refuseRefresh = true;
        assertEquals("reauthorize", assertThrows(MicrosoftLogin.Failure.class, () -> login.refresh(old)).key);
    }

    @Test public void bedrockOnlyCannotCreateJavaSession() throws Exception {
        Services services = new Services();
        services.entitlement = "game_minecraft_bedrock";
        assertEquals("license", assertThrows(MicrosoftLogin.Failure.class,
                () -> new MicrosoftLogin(services).refresh(account(ID, "A", "grant+&"))).key);
        assertEquals(0, services.profilesFetched);
    }

    @Test public void cancelledDeviceCodeDoesNotPoll() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        Services services = new Services();
        MicrosoftLogin login = new MicrosoftLogin((url, type, body, token) -> {
            calls.incrementAndGet();
            return services.request(url, type, body, token);
        });
        try {
            assertThrows(InterruptedException.class, () -> login.signIn(CLIENT, ignored -> Thread.currentThread().interrupt()));
            assertEquals(1, calls.get());
        } finally {
            Thread.interrupted();
        }
    }

    @Test public void storeSurvivesRestartAndStaleRefreshCannotRestoreRemovedAccount() throws Exception {
        Path dir = folder.newFolder().toPath();
        AccountStore store = new AccountStore(dir);
        AccountStore.Account first = AccountStore.Account.of(ID, "PlayerOne", CLIENT, "sample-refresh-only", ID);
        AccountStore.Account second = account(OTHER, "PlayerTwo", "two");
        store.update(null, first);
        store.update(null, second);
        AccountStore reopened = new AccountStore(dir);
        assertEquals(first.refreshToken, reopened.load().get(0).refreshToken);
        assertEquals(ID, reopened.load().get(0).skinHash);
        Path file = dir.resolve("accounts.dat");
        if (Platform.isWindows())
            assertFalse(new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).contains(first.refreshToken));
        else assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(file));
        AccountStore.Account rotated = account(ID, "NewName", "rotated");
        assertEquals(2, reopened.update(first, rotated).size());
        assertThrows(IOException.class, () -> store.update(first, null));
        reopened.update(rotated, null);
        assertThrows(IOException.class, () -> store.update(rotated, rotated));
        assertEquals(OTHER, store.load().get(0).id);
    }

    @Test public void corruptStoreIsPreserved() throws Exception {
        Path dir = folder.newFolder().toPath();
        Path file = dir.resolve("accounts.dat");
        byte[] invalid = {1, 2, 3, 4};
        Files.write(file, invalid);
        AccountStore store = new AccountStore(dir);
        assertThrows(IOException.class, () -> store.update(null, account(ID, "PlayerOne", "sample")));
        assertArrayEquals(invalid, Files.readAllBytes(file));
    }
}
