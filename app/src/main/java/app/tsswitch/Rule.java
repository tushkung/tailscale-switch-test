package app.tsswitch;

/**
 * The decisions, apart from Android, so they can be checked on their own (see checks/Check.java).
 *
 * One command, then wait. Tailscale is never asked again while an answer is due, never asked twice for the same
 * visit to an app, and not asked at all after it failed to answer, until the tunnel is seen up or the person says so.
 */
final class Rule {
    static final int NONE = 0, CONNECT = 1, DISCONNECT = 2;
    /** What step() found, for the log and the notification. */
    static final int UP = 1, UP_NOT_OURS = 2, DOWN = 3, DOWN_NOT_OURS = 4, NO_ANSWER = 5, NOT_CLOSED = 6;

    static final long ANSWER_MS = 20000, CLOSE_MS = 10000, LATE_MS = 120000, REST_MS = 3000;
    /** Tailscale takes its tunnel down and up again by itself, for one right after connecting. Up again this soon is the same tunnel. */
    static final long BLINK_MS = 10000;

    boolean ours, stuck;
    int sent = NONE, event;
    long sentAt, took;
    private boolean up, started, asked, closeFailed, wasBarred;
    private int barredCloses;
    private long downAt = Long.MIN_VALUE / 2, lateUntil = Long.MIN_VALUE / 2, blinkUntil = Long.MIN_VALUE / 2;

    /** Goes on from what was kept when the service last ran. */
    Rule(boolean ours, boolean stuck, int due, long now) {
        this.ours = ours;
        this.stuck = stuck;
        // When the last command went out is not kept, so the longest wait is taken.
        if (ours || stuck) lateUntil = now + LATE_MS;
        // Stopped while an answer was due: go on waiting for it, do not ask again.
        if (due != NONE) { sent = due; sentAt = now; asked = due == CONNECT; }
        downAt = now;
    }

    /**
     * Should the tunnel be up now? With the screen on: only while a chosen app is in front. With it off: only when
     * that was asked for, the phone is plugged in and the screen has been off for a while, so that backups can run.
     */
    static boolean want(boolean on, boolean screenOn, boolean chosenInFront, boolean whilePlugged, boolean plugged, boolean restedOff) {
        if (!on) return false;
        return screenOn ? chosenInFront : whilePlugged && plugged && restedOff;
    }

    /** One look at the world. Returns the command to send now, if any, and leaves what happened in event. */
    int step(long now, boolean want, boolean nowUp, boolean tailscaleInFront) { return step(now, want, nowUp, tailscaleInFront, false); }

    /** barred: an app that refuses to work with a VPN is in front. The tunnel is then closed whoever opened it. */
    int step(long now, boolean want, boolean nowUp, boolean tailscaleInFront, boolean barred) {
        if (barred) want = false;
        if (barred && !wasBarred) { closeFailed = false; barredCloses = 0; }
        wasBarred = barred;
        event = 0;
        if (!started) {
            started = true;
            up = nowUp;
            if (up) stuck = false;
            if (sent == (up ? CONNECT : DISCONNECT)) sent = NONE;
        }
        else if (nowUp != up) {
            up = nowUp;
            took = now - sentAt;
            if (up) {
                // Ours if we asked and it is not the person doing it by hand in the Tailscale app, even if it came late.
                ours = ours && !tailscaleInFront && (sent == CONNECT || now < lateUntil || now < blinkUntil);
                event = ours ? UP : UP_NOT_OURS;
                stuck = false;
            } else {
                event = sent == DISCONNECT ? DOWN : DOWN_NOT_OURS;
                // Not our doing: ours a little longer, in case it only blinks.
                ours = ours && sent != DISCONNECT && !tailscaleInFront;
                blinkUntil = ours ? now + BLINK_MS : now;
                lateUntil = now;
                downAt = now;
            }
            sent = NONE;
            closeFailed = false;
        }

        if (sent == CONNECT && now - sentAt >= ANSWER_MS) {
            sent = NONE;
            stuck = true;
            event = NO_ANSWER;
        } else if (sent == DISCONNECT && now - sentAt >= CLOSE_MS) {
            sent = NONE;
            closeFailed = true;
            event = NOT_CLOSED;
        }
        // Once the person is in the Tailscale app, what comes up next is theirs.
        if (!up && ours && (tailscaleInFront || sent == NONE && now >= lateUntil && now >= blinkUntil)) ours = false;

        if (!want) asked = false;
        else closeFailed = false;

        if (sent != NONE) {
            if (want && sent == CONNECT) asked = true;
            return NONE;
        }
        if (want && !up && !asked && !stuck && now - downAt >= REST_MS && now >= blinkUntil) {
            asked = true;
            ours = true;
            lateUntil = now + LATE_MS;
            return send(CONNECT, now);
        }
        if (want && up) asked = true;
        if (!want && up && ours && !closeFailed && !barred) return send(DISCONNECT, now);
        // A tunnel that something keeps opening again is not fought over for ever.
        if (barred && up && !closeFailed && barredCloses < 3) { barredCloses++; return send(DISCONNECT, now); }
        return NONE;
    }

    private int send(int what, long now) {
        sent = what;
        sentAt = now;
        return what;
    }

    /** The person says Tailscale works again. Not before the last command can no longer take effect: returns the wait left. */
    long retry(long now) {
        if (stuck && now < lateUntil) return lateUntil - now;
        stuck = false;
        asked = false;
        return 0;
    }

    /** Forgets that this visit was already seen, when nothing is due. Used once when a chosen app is in front and nothing happens. */
    void lookAgain() { if (sent == NONE && !stuck) asked = false; }

    boolean wasAsked() { return asked; }

    /** Is there something left to see through before the watching may stop? */
    boolean busy() { return sent != NONE || ours && !(up && closeFailed); }
}
