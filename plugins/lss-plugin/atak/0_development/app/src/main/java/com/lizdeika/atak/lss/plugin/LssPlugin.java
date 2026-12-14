package com.lizdeika.atak.lss.plugin;

import android.content.Context;

import com.atak.plugins.impl.AbstractPlugin;
import com.atak.plugins.impl.PluginContextProvider;
import com.lizdeika.atak.lss.LssMapComponent;

import gov.tak.api.plugin.IServiceController;

/**
 * Entry point referenced from assets/plugin.xml (ATAK 5.x IPlugin API).
 * Wires the toolbar tool and the map component into ATAK.
 */
public class LssPlugin extends AbstractPlugin {

    public LssPlugin(IServiceController serviceController) {
        super(serviceController,
                new LssTool(pluginContext(serviceController)),
                new LssMapComponent());
    }

    private static Context pluginContext(IServiceController serviceController) {
        return serviceController.getService(PluginContextProvider.class)
                .getPluginContext();
    }
}
