import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.client.main.Main;

public class Start
{
    public static void main(String[] args)
    {
        Main.main(withDevelopmentDefaults(args));
    }

    static String[] withDevelopmentDefaults(String[] args)
    {
        List<String> options = new ArrayList<>(Arrays.asList(args));
        String[] defaults = {"--version", "mcp", "--accessToken", "0", "--assetsDir", "assets", "--assetIndex", "1.8", "--userProperties", "{}"};
        for (int i = 0; i < defaults.length; i += 2) {
            String key = defaults[i];
            if (options.stream().noneMatch(arg -> arg.equals(key) || arg.startsWith(key + "="))) {
                options.add(key);
                options.add(defaults[i + 1]);
            }
        }
        return options.toArray(new String[0]);
    }

    public static <T> T[] concat(T[] first, T[] second)
    {
        T[] result = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }
}
