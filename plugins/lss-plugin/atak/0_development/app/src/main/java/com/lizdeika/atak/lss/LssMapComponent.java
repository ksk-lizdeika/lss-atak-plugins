package com.lizdeika.atak.lss;

import android.content.Context;
import android.content.Intent;

import com.atakmap.android.cot.CotMapComponent;
import com.atakmap.android.dropdown.DropDownMapComponent;
import com.atakmap.android.ipc.AtakBroadcast.DocumentedIntentFilter;
import com.atakmap.android.maps.MapView;
import com.lizdeika.atak.lss.files.DownloadedFileManager;
import com.lizdeika.atak.lss.log.LssCardHistory;
import com.lizdeika.atak.lss.log.LssLogger;

/**
 * Lives as long as the plugin is loaded. Owns logger state, card history,
 * the file index, the LOGIN QR worker and the drop-down.
 */
public class LssMapComponent extends DropDownMapComponent {

    private LssDropDownReceiver dropDown;
    private LoginQrProcessor processor;

    @Override
    public void onCreate(final Context context, Intent intent, final MapView view) {
        // plugin views use the plugin theme, not ATAK's
        context.setTheme(R.style.ATAKPluginTheme);
        super.onCreate(context, intent, view);

        LssLogger log = LssLogger.get();
        try {
            log.load();
            LssCardHistory cards = new LssCardHistory();
            cards.load();
            DownloadedFileManager files = new DownloadedFileManager();
            files.load();
            processor = new LoginQrProcessor(view, files, cards);
            dropDown = new LssDropDownReceiver(view, context, files, cards, processor);

            DocumentedIntentFilter filter = new DocumentedIntentFilter();
            filter.addAction(LssDropDownReceiver.SHOW_PLUGIN, "Show the LSS panel");
            registerDropDownReceiver(dropDown, filter);

            log.info(LssButtons.SYSTEM, "LSS initialized.");
            CotMapComponent cmc = CotMapComponent.getInstance();
            if (cmc != null) {
                log.success(LssButtons.SYSTEM, "ATAK connection established.");
                if (cmc.isServerConnected())
                    log.info(LssButtons.SYSTEM, "TAK server connected.");
                else
                    log.info(LssButtons.SYSTEM, "No TAK server connected.");
            } else {
                log.warn(LssButtons.SYSTEM, "ATAK CoT component not ready yet.");
            }
        } catch (Exception e) {
            log.error(LssButtons.SYSTEM, "LSS initialization failed", e);
        }
    }

    @Override
    protected void onDestroyImpl(Context context, MapView view) {
        if (dropDown != null) {
            dropDown.dispose();
            dropDown = null;
        }
        if (processor != null) {
            processor.shutdown();
            processor = null;
        }
        // console log lives only while the plugin is loaded: delete it on unload
        LssLogger.get().clear();
        super.onDestroyImpl(context, view);
    }
}
