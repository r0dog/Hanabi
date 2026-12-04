import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.minecraft.util.Session;
import org.junit.Test;
import static org.junit.Assert.*;

public class StartTest {
    @Test public void launcherArgumentsTakePrecedenceOverDevelopmentDefaults() {
        List<String> args = Arrays.asList(Start.withDevelopmentDefaults(new String[] {
                "--accessToken", "launcher-session", "--version=1.8.9", "--userType", "msa"}));
        assertEquals(1, Collections.frequency(args, "--accessToken"));
        assertEquals("launcher-session", args.get(args.indexOf("--accessToken") + 1));
        assertFalse(args.contains("--version"));
        assertTrue(args.contains("--version=1.8.9"));
        assertTrue(args.contains("--assetsDir"));
        assertEquals(Session.Type.MOJANG, new Session("LaunchUser", "id", "launcher-session", "msa").getSessionType());
    }
}
