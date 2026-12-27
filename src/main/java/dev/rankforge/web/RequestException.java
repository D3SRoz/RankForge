package dev.rankforge.web;

/** The request was understood but can't be applied. The message is shown to the user. */
final class RequestException extends Exception {
    private final int status;

    RequestException(int status, String message) {
        super(message);
        this.status = status;
    }

    /** The HTTP status to answer with. */
    int status() {
        return status;
    }
}
