package app.tsswitch;

/** The decisions, apart from Android, so they can be checked on their own. */
final class Rule {
    static final int NONE = 0, CONNECT = 1, DISCONNECT = 2;

    private Rule() { }

    /**
     * Should the tunnel be up now? With the screen on: only while a chosen app is in front. With it off: only when
     * that was asked for, the phone is charging and the screen has been off for a while, so that backups can run.
     */
    static boolean want(boolean on, boolean screenOn, boolean chosenInFront, boolean whileCharging, boolean charging, boolean restedOff) {
        if (!on) return false;
        return screenOn ? chosenInFront : whileCharging && charging && restedOff;
    }

    /** What to ask of Tailscale. A tunnel that somebody else opened is never closed. */
    static int act(boolean want, boolean up, boolean ours) {
        if (want && !up) return CONNECT;
        if (!want && up && ours) return DISCONNECT;
        return NONE;
    }

    /** Is the tunnel ours after this step? Ours from the moment we ask for it until it is down and unwanted. */
    static boolean ours(boolean want, boolean up, boolean ours) {
        if (want && !up) return true;
        if (!up) return false;
        return ours;
    }
}
