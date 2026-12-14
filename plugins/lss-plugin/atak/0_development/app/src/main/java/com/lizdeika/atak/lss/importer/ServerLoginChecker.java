package com.lizdeika.atak.lss.importer;

import com.atakmap.android.cot.CotMapComponent;
import com.atakmap.comms.TAKServer;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * After a data package with a TAK server connection was handed to ATAK, waits
 * until the server shows up in ATAK's server list and connects.
 * Runs on a background thread.
 */
public final class ServerLoginChecker {

    public enum Result {
        CONNECTED, ADDED_NOT_CONNECTED, NOT_FOUND
    }

    public interface Progress {
        void onState(String text);
    }

    private ServerLoginChecker() {
    }

    public static Result await(String connectString, long timeoutMs,
            Progress progress, AtomicBoolean cancel) throws InterruptedException {
        String want = normalize(connectString);
        long end = System.currentTimeMillis() + timeoutMs;
        boolean seen = false;
        while (System.currentTimeMillis() < end && !cancel.get()) {
            TAKServer s = find(want);
            if (s != null) {
                if (!seen) {
                    seen = true;
                    progress.onState("Server added to ATAK, connecting…");
                }
                if (s.isConnected())
                    return Result.CONNECTED;
            }
            Thread.sleep(1000);
        }
        return seen ? Result.ADDED_NOT_CONNECTED : Result.NOT_FOUND;
    }

    private static TAKServer find(String want) {
        CotMapComponent cmc = CotMapComponent.getInstance();
        if (cmc == null)
            return null;
        TAKServer[] servers = cmc.getServers();
        if (servers == null)
            return null;
        for (TAKServer s : servers) {
            if (s != null && want.equals(normalize(s.getConnectString())))
                return s;
        }
        return null;
    }

    private static String normalize(String cs) {
        return cs == null ? "" : cs.trim().toLowerCase(Locale.US);
    }
}
