package app.tsswitch;

/** Runs without Android: javac with Rule.java, then java app.tsswitch.Check. */
public class Check {
    static Rule r; static long now; static boolean up, bank; static int connects, disconnects, noAnswer, notClosed;
    static void fresh() { r = new Rule(false, false, 0, 0); now = 1000000; up = false; connects = disconnects = noAnswer = notClosed = 0; r.step(now, false, up, false); }
    /** Time passes in looks of 250 ms. */
    static void pass(long ms, boolean want, boolean ts) {
        for (long end = now + ms; now < end; ) {
            now += 250;
            int a = r.step(now, want, up, ts, bank);
            if (a == Rule.CONNECT) connects++;
            if (a == Rule.DISCONNECT) disconnects++;
            if (r.event == Rule.NO_ANSWER) noAnswer++;
            if (r.event == Rule.NOT_CLOSED) notClosed++;
        }
    }
    static void must(boolean ok, String what) { if (!ok) throw new AssertionError(what); System.out.println("ok  " + what); }

    public static void main(String[] x) {
        must(!Rule.want(false, true, true, true, true, true), "switched off wants nothing");
        must(Rule.want(true, true, true, false, false, false), "a chosen app in front wants the tunnel");
        must(!Rule.want(true, true, false, true, true, true), "another app in front does not, even plugged in");
        must(!Rule.want(true, false, true, true, true, false), "screen just turned off: not yet");
        must(Rule.want(true, false, false, true, true, true), "screen off for a while and plugged in: yes");
        must(!Rule.want(true, false, true, true, false, true), "screen off and not plugged in: no");

        fresh(); pass(500, true, false); up = true; pass(60000, true, false);
        must(connects == 1 && r.ours, "opens once and owns it");
        pass(250, false, false);
        must(disconnects == 1, "closes at once on leaving, for the bank apps");
        up = false; pass(5000, false, false);
        must(disconnects == 1 && !r.ours && !r.busy(), "closes once, then owns nothing");

        fresh(); pass(600000, true, false);
        must(connects == 1 && noAnswer == 1 && r.stuck, "no answer in 10 minutes: one command, one alarm");
        for (int i = 0; i < 20; i++) { pass(5000, false, false); pass(5000, true, false); }
        must(connects == 1, "stuck: no command however often the app is opened");
        up = true; pass(500, false, true); up = false; pass(5000, false, true); pass(500, true, false);
        must(connects == 2 && !r.stuck, "works again once the tunnel was seen up");

        fresh(); pass(600000, true, false); pass(1000, false, false); r.retry(now); pass(500, true, false);
        must(connects == 2, "works again when the person says so");

        fresh(); pass(1000, true, false); pass(2000, false, false); pass(1000, true, false); pass(2000, false, false);
        must(connects == 1, "leaving and coming back while waiting sends nothing more");
        up = true; pass(500, false, false);
        must(disconnects == 1, "left before it came up: closed when it does");

        fresh(); pass(1000, true, false); pass(40000, false, false); up = true; pass(500, false, false);
        must(noAnswer == 1 && disconnects == 1, "came up late, after the alarm: still closed");

        fresh(); pass(30000, true, false); pass(1000, false, true); up = true; pass(60000, false, false);
        must(disconnects == 0 && !r.ours, "the person opened it by hand in Tailscale: left alone");

        fresh(); up = true; pass(1000, false, false); pass(1000, true, false); pass(60000, false, false);
        must(connects == 0 && disconnects == 0, "a tunnel that was already up is used and never closed");

        fresh(); pass(500, true, false); up = true; pass(500, true, false); up = false; pass(500, true, false); up = true; pass(20000, true, false);
        must(r.ours && connects == 1, "the tunnel blinks right after connecting (30/12 13:54:58): still ours");
        pass(500, false, false);
        must(disconnects == 1, "and is closed on leaving");
        up = false; pass(1000, false, false); up = true; pass(60000, false, false);
        must(!r.ours && disconnects == 1, "opened by hand after our close: the person's");
        fresh(); pass(500, true, false); up = true; pass(500, true, false); up = false; pass(500, false, false); up = true; pass(500, false, false);
        must(disconnects == 1, "blinks while the person leaves: closed when it is back");
        fresh(); pass(500, true, false); up = true; pass(500, true, false); up = false; pass(15000, false, false); up = true; pass(60000, false, false);
        must(disconnects == 0 && !r.ours, "up again much later: the person's");

        fresh(); pass(500, true, false); up = true; pass(500, true, false); up = false; pass(60000, true, false);
        must(connects == 1, "the person turned it off while in the app: not turned on again");

        fresh();
        for (int i = 0; i < 10; i++) { pass(500, true, false); up = r.sent == Rule.CONNECT || up; pass(250, true, false); pass(250, false, false); if (r.sent == Rule.DISCONNECT) up = false; pass(250, false, false); }
        must(connects <= 5, "flicking between apps: at least 3 s of rest between a close and the next open (" + connects + " of 10)");

        fresh(); pass(500, true, false); up = true; pass(500, true, false); pass(60000, false, false);
        must(disconnects == 1 && notClosed == 1 && !r.busy(), "does not close: one command, one alarm");

        r = new Rule(true, false, 0, now); connects = disconnects = 0; up = true; pass(500, false, false);
        must(disconnects == 1, "restarted while its own tunnel was up: closes it");
        r = new Rule(false, true, 0, now); connects = 0; up = false; pass(60000, true, false);
        must(connects == 0, "restarted while stuck: still quiet");
        r = new Rule(true, false, Rule.CONNECT, now); connects = noAnswer = 0; up = false; pass(60000, true, false);
        must(connects == 0 && noAnswer == 1, "restarted while waiting: waits on, does not ask again");
        r = new Rule(true, false, Rule.CONNECT, now); disconnects = 0; up = false; pass(5000, false, false); up = true; pass(500, false, false);
        must(disconnects == 1, "restarted while waiting, came up after leaving: closed");

        fresh(); pass(1000, true, false); pass(30000, false, false);
        must(r.busy(), "after the alarm the watching goes on for a late answer");
        pass(120000, false, false);
        must(!r.busy(), "but not for ever");

        r = new Rule(true, false, Rule.DISCONNECT, now); connects = disconnects = 0; up = true; pass(5000, false, false);
        must(disconnects == 0 && connects == 0, "restarted while closing: waits on, does not ask again");
        up = false; pass(2500, true, false);
        must(connects == 0, "and rests before the next open");
        pass(2000, true, false);
        must(connects == 1, "then opens");

        fresh(); pass(25000, true, false);
        must(r.stuck && r.retry(now) > 0 && r.stuck, "try again is refused while the old command may still take effect");
        pass(100000, true, false);
        must(r.retry(now) == 0 && !r.stuck, "and allowed after that");

        fresh(); pass(30000, true, false);
        r = new Rule(r.ours, r.stuck, r.sent, now); disconnects = connects = 0; pass(1000, false, false);
        must(r.ours && r.retry(now) > 0, "killed 20 to 120 s after the command: still ours, still no retry");
        up = true; pass(500, false, false);
        must(disconnects == 1 && connects == 0, "and what comes up late is closed");

        fresh(); up = true; pass(5000, false, false); bank = true; pass(250, false, false);
        must(disconnects == 1, "a bank app in front: closed although the person opened it");
        up = false; pass(60000, false, false); bank = false;
        must(disconnects == 1 && connects == 0, "once");
        fresh(); pass(500, true, false); bank = true; pass(1000, true, false); up = true; pass(250, true, false);
        must(disconnects == 1, "still coming up when the bank app opens: closed at once");
        bank = false;
        fresh(); up = true; pass(1000, false, false); bank = true;
        for (int i = 0; i < 20; i++) { pass(250, false, false); up = false; pass(1000, false, false); up = true; pass(1000, false, false); }
        must(disconnects == 3, "something keeps opening it: given up after three");
        bank = false; pass(1000, false, false); bank = true; pass(250, false, false); bank = false;
        must(disconnects == 4, "and tried again at the next visit");

        fresh(); pass(500, true, false); up = true; pass(500, true, false); up = false; pass(500, true, false); pass(500, false, false); pass(4000, true, false);
        must(connects == 1, "left and came back while it blinks: not asked again yet");
        pass(10000, true, false);
        must(connects == 2, "asked once it is clear that it stays down");
    }
}
