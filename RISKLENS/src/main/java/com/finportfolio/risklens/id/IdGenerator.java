package com.finportfolio.risklens.id;

/** Produces unique evaluation identifiers of the form {@code evl_<24 hex>}. */
public interface IdGenerator {

    String nextId();
}
