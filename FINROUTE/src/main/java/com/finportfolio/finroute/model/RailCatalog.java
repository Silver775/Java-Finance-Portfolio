package com.finportfolio.finroute.model;

import java.util.List;

/** Validated rail configuration in file order. */
public record RailCatalog(List<Rail> rails) {

    public RailCatalog {
        rails = List.copyOf(rails);
    }
}
