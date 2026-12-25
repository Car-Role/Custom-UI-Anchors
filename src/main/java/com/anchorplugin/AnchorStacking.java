/*
 * Copyright (c) 2024, Car_role
 * All rights reserved.
 */
package com.anchorplugin;

public enum AnchorStacking {
    VERTICAL("Vertical"),
    HORIZONTAL("Horizontal"),
    FILL_HORIZONTAL("Fill-Horizontal"),
    FILL_VERTICAL("Fill-Vertical");

    private final String label;

    AnchorStacking(String label) {
        this.label = label;
    }

    /** The name shown in the side panel. */
    String label() {
        return label;
    }
}
