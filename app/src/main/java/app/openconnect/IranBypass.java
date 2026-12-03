package app.openconnect;

import android.content.Context;
import android.net.IpPrefix;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Iranian IPv4 ranges used to keep local traffic outside the OpenConnect tunnel. */
public final class IranBypass {
    private static volatile List<IpPrefix> cached;

    private IranBypass() { }

    public static List<IpPrefix> prefixes(Context context) {
        List<IpPrefix> result = cached;
        if (result != null) return result;
        synchronized (IranBypass.class) {
            if (cached != null) return cached;
            List<IpPrefix> loaded = new ArrayList<>();
            load(context, "iran_ipv4.txt", loaded);
            load(context, "iran_domains_ipv4.txt", loaded);
            cached = Collections.unmodifiableList(loaded);
            return cached;
        }
    }

    private static void load(Context context, String asset, List<IpPrefix> target) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open(asset), StandardCharsets.US_ASCII))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                int slash = line.indexOf('/');
                if (slash <= 0) continue;
                try {
                    InetAddress address = InetAddress.getByName(line.substring(0, slash));
                    int bits = Integer.parseInt(line.substring(slash + 1).trim());
                    if (address.getAddress().length == 4) {
                        target.add(new IpPrefix(address, bits));
                    }
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
    }
}
