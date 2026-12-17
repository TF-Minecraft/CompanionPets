package net.tfminecraft.companionpets.gui;

import net.kyori.adventure.text.Component;

import net.tfminecraft.companionpets.pet.Need;
import net.tfminecraft.companionpets.pet.NeedBand;
import net.tfminecraft.companionpets.text.PetTexts;
import net.tfminecraft.companionpets.text.Texts;

public final class StatLook {
    private static final int SEGMENTS = 10;
    private static final String SEGMENT = "■";
    private StatLook() {
    }

    /** How good a stat is, as the last part of a message key. */
    private static String band(double value) {
        return switch (NeedBand.of(value)) {
            case STABLE -> "good";
            case LOW -> "low";
            case CRITICAL -> "critical";
        };
    }

    public static Component bar(double value) {
        return bar(value, band(value));
    }

    /**
     * @param value from 0 to 100
     * @param look its colours, a key under menu.bar
     */
    public static Component bar(double value, String look) {
        double clamped = Math.max(0.0, Math.min(100.0, value));
        int filled = (int) Math.round(clamped / 100.0 * SEGMENTS);
        if (filled == 0 && clamped > 0.0) {
            filled = 1;
        }
        return Texts.part("menu.bar." + look, "full", SEGMENT.repeat(filled), "empty", SEGMENT.repeat(SEGMENTS - filled));
    }

    public static String state(Need need, double value) {
        return Texts.word("need." + PetTexts.id(need) + "." + band(value));
    }

    /** A text in the colour of a stat. */
    public static Component coloured(double value, String text) {
        return Texts.part("menu.state." + band(value), "state", text);
    }

    public static String bondState(double bond) {
        if (bond >= 85.0) {
            return Texts.word("bond.devoted");
        }
        if (bond >= 60.0) {
            return Texts.word("bond.loyal");
        }
        if (bond >= 30.0) {
            return Texts.word("bond.friendly");
        }
        return Texts.word("bond.wary");
    }
}
