package com.lizdeika.atak.lss;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Central configuration of the LSS cards. Cards are laid out 3 per row,
 * left-to-right, top-to-bottom. Change names, icons, colours, descriptions
 * and actions here only.
 */
public final class LssButtons {

    public enum Action {
        LOGIN_QR,
        CHANGE_CALLSIGN,
        /** Only writes an entry to the console / card history. */
        LOG_ONLY,
        /** Places a marker of {@link Card#markerType} at the own position. */
        PLACE_MARKER,
        DOWNLOADED_FILES,
        PLACEHOLDER
    }

    // icon tints
    public static final int ACCENT = 0xFF4FC3F7;
    public static final int ORANGE = 0xFFFFA726; // sensor / equipment
    /** No tint: the icon keeps its own colours (affiliation frames). */
    public static final int NO_TINT = 0;

    public static final class Card {
        /** Stable id, also used as the console "card" tag. */
        public final String id;
        public final int number;
        public final String name;
        /** Picture icon (vector drawable). */
        public final int iconRes;
        /** Tint for single-colour icons, or {@link #NO_TINT}. */
        public final int iconTint;
        public final String description;
        public final Action action;
        public final boolean enabled;
        /** CoT type for PLACE_MARKER cards. */
        public final String markerType;
        /** Callsign prefix for PLACE_MARKER cards (null = ATAK default naming). */
        public final String markerPrefix;
        /**
         * Name of an ATAK drawable to use instead of iconRes (Point Dropper
         * icons: unknown, neutral, hostile, friendly, sensor). iconRes is the
         * fallback if ATAK does not have it.
         */
        public String atakIcon;

        Card withAtakIcon(String name) {
            this.atakIcon = name;
            return this;
        }

        Card(int number, String name, int iconRes, int iconTint, String description,
                Action action, String markerType, String markerPrefix) {
            this.id = name;
            this.number = number;
            this.name = name;
            this.iconRes = iconRes;
            this.iconTint = iconTint;
            this.description = description;
            this.action = action;
            this.enabled = true;
            this.markerType = markerType;
            this.markerPrefix = markerPrefix;
        }

        Card(int number, String name, int iconRes, String description, Action action) {
            this(number, name, iconRes, ACCENT, description, action, null, null);
        }
    }

    public static final int COLUMNS = 5;

    /** The action cards, in grid order. */
    public static final List<Card> CARDS;

    /** File manager card (currently not shown in the panel). */
    public static final Card FILES_CARD = new Card(0, "DOWNLOADED FILES",
            R.drawable.lss_ic_files,
            "View and manage all files downloaded through LOGIN QR.",
            Action.DOWNLOADED_FILES);

    public static final String SYSTEM = "SYSTEM";
    public static final String FILES = FILES_CARD.id;

    static {
        List<Card> c = new ArrayList<>();
        // row 1
        c.add(new Card(1, "LOGIN QR", R.drawable.lss_ic_qr,
                "Scan a QR code and download an ATAK ZIP package.", Action.LOGIN_QR));
        c.add(new Card(2, "CALLSIGN", R.drawable.lss_ic_callsign,
                "Change this device callsign.", Action.CHANGE_CALLSIGN));
        c.add(new Card(3, "LEAVE TOC", R.drawable.lss_ic_leave,
                "Log that I am leaving the TOC.", Action.LOG_ONLY));
        // row 2
        c.add(new Card(4, "BACK TO TOC", R.drawable.lss_ic_back,
                "Log that I am back at the TOC.", Action.LOG_ONLY));
        c.add(new Card(5, "SENSOR CAMERA", R.drawable.lss_ic_camera, ORANGE,
                "Place a camera sensor at my position.", Action.PLACE_MARKER,
                "b-m-p-s-p-loc", "Sensor Camera").withAtakIcon("sensor"));
        c.add(new Card(6, "MESHCORE ANTENNA", R.drawable.lss_ic_antenna, ORANGE,
                "Place a MeshCore antenna at my position.", Action.PLACE_MARKER,
                "a-f-G-E-S", "MeshCore"));
        // row 3
        c.add(new Card(7, "UNKNOWN", R.drawable.lss_ic_unknown, NO_TINT,
                "Place an unknown (yellow) marker at my position.", Action.PLACE_MARKER,
                "a-u-G", null).withAtakIcon("unknown"));
        c.add(new Card(8, "NEUTRAL", R.drawable.lss_ic_neutral, NO_TINT,
                "Place a neutral (green) marker at my position.", Action.PLACE_MARKER,
                "a-n-G", null).withAtakIcon("neutral"));
        c.add(new Card(9, "ENEMY", R.drawable.lss_ic_hostile, NO_TINT,
                "Place an enemy (red, hostile) marker at my position.", Action.PLACE_MARKER,
                "a-h-G", null).withAtakIcon("hostile"));
        // row 4
        c.add(new Card(10, "FRIEND", R.drawable.lss_ic_friend, NO_TINT,
                "Place a friendly (blue) marker at my position.", Action.PLACE_MARKER,
                "a-f-G", null).withAtakIcon("friendly"));
        CARDS = Collections.unmodifiableList(c);
    }

    public static Card byId(String id) {
        for (Card c : CARDS)
            if (c.id.equals(id))
                return c;
        return FILES_CARD.id.equals(id) ? FILES_CARD : null;
    }

    private LssButtons() {
    }
}
