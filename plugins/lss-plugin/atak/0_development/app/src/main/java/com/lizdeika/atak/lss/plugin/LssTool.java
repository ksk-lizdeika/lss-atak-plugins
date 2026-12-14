package com.lizdeika.atak.lss.plugin;

import android.content.Context;

import com.atak.plugins.impl.AbstractPluginTool;
import com.lizdeika.atak.lss.LssDropDownReceiver;
import com.lizdeika.atak.lss.R;

/**
 * Toolbar button "LSS". Tapping it broadcasts {@link LssDropDownReceiver#SHOW_PLUGIN}.
 */
public class LssTool extends AbstractPluginTool {

    public LssTool(Context context) {
        super(context,
                context.getString(R.string.app_name),
                context.getString(R.string.app_name),
                context.getResources().getDrawable(R.drawable.lss_tool_icon),
                LssDropDownReceiver.SHOW_PLUGIN);
    }
}
