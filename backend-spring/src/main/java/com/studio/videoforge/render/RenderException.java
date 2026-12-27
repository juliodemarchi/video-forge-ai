package com.studio.videoforge.render;

public class RenderException extends Exception {

    private final String code;
    private final boolean transientFailure;

    public RenderException(String code, boolean transientFailure, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
        this.transientFailure = transientFailure;
    }

    public String code() {
        return code;
    }

    /** Indica se vale a pena tentar de novo com a mesma entrada. */
    public boolean isTransient() {
        return transientFailure;
    }
}
