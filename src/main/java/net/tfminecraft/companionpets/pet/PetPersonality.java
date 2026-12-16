package net.tfminecraft.companionpets.pet;

import java.util.UUID;

public enum PetPersonality {
    FRIENDLY, PLAYFUL, SHY, TERRITORIAL, GRUMPY;

    public boolean badTemper() {
        return this == TERRITORIAL || this == GRUMPY;
    }

    public static PetPersonality forId(UUID id) {
        int roll = Math.floorMod(id.hashCode(), 100);
        if (roll < 30) return FRIENDLY;
        if (roll < 55) return PLAYFUL;
        if (roll < 75) return SHY;
        if (roll < 90) return TERRITORIAL;
        return GRUMPY;
    }
}
