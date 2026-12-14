package com.lizdeika.atak.lss.importer;

import android.content.Intent;

import com.atakmap.android.importexport.ImportExportMapComponent;
import com.atakmap.android.ipc.AtakBroadcast;
import com.atakmap.android.maps.MapView;

import java.io.File;

/**
 * Hands files to ATAK's own import (Import Manager / import sorters), which
 * moves each type to its native ATAK destination: data packages are extracted
 * by the mission package importer (prefs -> server connections, .p12 -> cert
 * store, map sources -> imagery), KML/KMZ/GPX -> overlays, etc.
 */
public final class AtakFileImporter {

    private AtakFileImporter() {
    }

    /**
     * Queues the import on ATAK's main thread. ATAK copies the file
     * (importInPlace=false), so the LSS staging copy stays untouched.
     */
    public static void importFile(final MapView mapView, final File file,
            final boolean promptOnMultipleMatch) {
        mapView.post(() -> {
            Intent i = new Intent(ImportExportMapComponent.USER_HANDLE_IMPORT_FILE_ACTION);
            i.putExtra("filepath", file.getAbsolutePath());
            i.putExtra("importInPlace", false);
            i.putExtra("promptOnMultipleMatch", promptOnMultipleMatch);
            i.putExtra("showNotificationsDuringImport", true);
            AtakBroadcast.getInstance().sendBroadcast(i);
        });
    }
}
