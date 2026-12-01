package edu.hitsz.net;

/** One failed call: either a business code from the server or a transport problem. */
public final class ApiException extends Exception {
    public static final int NETWORK = -1;
    public static final int BAD_RESPONSE = -2;

    private final int code;

    public ApiException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }

    public boolean isNetwork() {
        return code == NETWORK;
    }
}
