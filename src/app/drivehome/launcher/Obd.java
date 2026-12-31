package app.drivehome.launcher;

import android.bluetooth.*;
import java.io.*;
import java.net.*;
import java.util.*;

/** Talks to an ELM327 adapter over Bluetooth or Wi-Fi on its own thread and keeps the latest readings. */
final class Obd implements Runnable {
    static final int LOAD = 0x04, COOLANT = 0x05, RPM = 0x0C, SPEED = 0x0D, INTAKE = 0x0F, THROTTLE = 0x11, FUEL = 0x2F, OIL = 0x5C, VOLT = 0x142;
    static final int[] PIDS = {RPM, SPEED, COOLANT, LOAD, THROTTLE, INTAKE, FUEL, OIL, VOLT};
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    static final class Codes {
        final List<String> stored = new ArrayList<>(), pending = new ArrayList<>();
        boolean complete = true, answered;
        long at;
    }
    private final Map<Integer, Float> val = new HashMap<>();
    private final Map<Integer, Long> when = new HashMap<>();
    private final String address;
    private volatile boolean stop, readCodes, clearCodes;
    volatile boolean live;
    volatile String status = "Connecting to the adapter";
    volatile Codes codes;
    volatile String clearResult;
    private Closeable link;
    private InputStream in;
    private OutputStream out;
    private boolean can;

    /** address is a Bluetooth MAC, or "tcp:host:port". */
    Obd(String address) { this.address = address; new Thread(this, "obd").start(); }

    /** Latest value, or NaN when missing or older than 10 seconds. */
    float get(int pid) {
        synchronized (val) {
            Long t = when.get(pid);
            return t == null || System.nanoTime() - t > 10_000_000_000L ? Float.NaN : val.get(pid);
        }
    }
    void requestCodes() { codes = null; readCodes = true; }
    void requestClear() { clearResult = null; clearCodes = true; }
    boolean busyWithCodes() { return readCodes; }
    void close() { stop = true; shut(); }
    private void shut() { try { Closeable l = link; if (l != null) l.close(); } catch (Exception e) { } }

    @Override public void run() {
        int wait = 3000;
        while (!stop) {
            try {
                connect();
                wait = 3000;
                poll();
            } catch (SecurityException e) {
                status = "Allow Bluetooth for Drive Home in Android settings";
            } catch (Exception e) {
                status = live ? "Adapter disconnected, trying again" : e instanceof ObdException ? e.getMessage() : "Can't reach the adapter. Check it is plugged in";
            }
            live = false;
            shut();
            for (int i = 0; i < wait && !stop; i += 200) nap(200);
            wait = Math.min(30000, wait * 2);
        }
    }
    static final class ObdException extends IOException { ObdException(String m) { super(m); } }
    private static void nap(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { } }

    private void connect() throws IOException {
        if (address.startsWith("tcp:")) {
            int i = address.lastIndexOf(':');
            Socket s = new Socket();
            link = s;
            s.connect(new InetSocketAddress(address.substring(4, i), Integer.parseInt(address.substring(i + 1))), 5000);
            in = s.getInputStream(); out = s.getOutputStream();
        } else {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a == null || !a.isEnabled()) throw new ObdException("Switch Bluetooth on");
            BluetoothDevice d = a.getRemoteDevice(address);
            BluetoothSocket s = d.createRfcommSocketToServiceRecord(SPP);
            link = s;
            try { s.connect(); }
            catch (IOException e) {
                s.close();
                s = d.createInsecureRfcommSocketToServiceRecord(SPP);
                link = s;
                s.connect();
            }
            in = s.getInputStream(); out = s.getOutputStream();
        }
        if (stop) throw new IOException("stopped");
        ask("ATZ", 4000);
        for (String s : new String[]{"ATE0", "ATL0", "ATS0", "ATH0", "ATSP0"}) ask(s, 2000);
        status = "Waiting for the car. Turn the ignition on";
    }

    private void poll() throws IOException {
        Set<Integer> have = null;
        long slow = 0;
        int misses = 0;
        while (!stop) {
            if (have == null) {
                String r = ask("0100", 12000);
                have = supported(r, 0x00);
                if (have.isEmpty()) { have = null; nap(3000); continue; }
                if (have.contains(0x20)) have.addAll(supported(ask("0120", 4000), 0x20));
                if (have.contains(0x40)) have.addAll(supported(ask("0140", 4000), 0x40));
                String n = ask("ATDPN", 2000).replaceAll("[^0-9A-F]", "");
                can = n.isEmpty() || "6789ABC".indexOf(n.charAt(n.length() - 1)) >= 0;
                live = true;
                status = "Live from your car";
            }
            if (clearCodes) {
                String r = ask("04", 8000);
                clearResult = r.contains("44") ? "Codes cleared" : "The car refused. Turn the ignition on with the engine off, then try again";
                clearCodes = false;
                readCodes = true;
            }
            if (readCodes) {
                Codes c = new Codes();
                String a = ask("03", 8000), b = ask("07", 8000);
                c.answered = answered(a, "43");
                c.complete = parseCodes(a, "43", can, c.stored) & parseCodes(b, "47", can, c.pending);
                c.at = System.currentTimeMillis();
                codes = c;
                readCodes = false;
            }
            boolean any = read(have, RPM) | read(have, SPEED);
            if (System.nanoTime() - slow > 2_000_000_000L || slow == 0) {
                slow = System.nanoTime();
                for (int i = 2; i < PIDS.length; i++) any |= read(have, PIDS[i]);
            }
            misses = any ? 0 : misses + 1;
            if (misses > 5) { live = false; status = "Waiting for the car. Turn the ignition on"; have = null; misses = 0; nap(2000); }
            nap(60);
        }
    }

    private boolean read(Set<Integer> have, int id) throws IOException {
        if (id == VOLT) {
            if (!have.contains(0x42)) {
                Float v = number(ask("ATRV", 2000));
                if (v == null) return false;
                put(VOLT, v);
                return false; // the adapter answers this even with the ignition off
            }
        } else if (!have.contains(id)) return false;
        int pid = id & 0xFF;
        Float v = decode(pid, ask(String.format(Locale.US, "01%02X", pid), 3000));
        if (v == null) return false;
        put(id, v);
        return true;
    }
    private void put(int id, float v) { synchronized (val) { val.put(id, v); when.put(id, System.nanoTime()); } }

    private String ask(String cmd, long timeout) throws IOException {
        while (in.available() > 0) in.read();
        out.write((cmd + "\r").getBytes("US-ASCII"));
        out.flush();
        StringBuilder b = new StringBuilder();
        long end = System.nanoTime() + timeout * 1_000_000L;
        while (System.nanoTime() < end) {
            if (stop) throw new IOException("stopped");
            if (in.available() == 0) { nap(4); continue; }
            int ch = in.read();
            if (ch < 0) throw new IOException("closed");
            if (ch == '>') return b.toString().toUpperCase(Locale.US);
            if (ch != 0) b.append((char) ch);
        }
        if (b.length() == 0) throw new ObdException("The adapter doesn't answer");
        return b.toString().toUpperCase(Locale.US);
    }

    // ---- parsing, kept static so it can be tested ----
    private static String[] lines(String r) {
        List<String> l = new ArrayList<>();
        for (String s : r.split("[\r\n]+")) { s = s.replace(" ", "").replace("SEARCHING...", ""); if (!s.isEmpty()) l.add(s); }
        return l.toArray(new String[0]);
    }
    private static int hex(String s, int i) { return Integer.parseInt(s.substring(i, i + 2), 16); }
    static boolean answered(String r, String head) {
        for (String s : lines(r)) if (s.startsWith(head) || s.startsWith("0:" + head)) return true;
        return false;
    }
    static Set<Integer> supported(String r, int base) {
        Set<Integer> out = new HashSet<>();
        String head = String.format(Locale.US, "41%02X", base);
        for (String s : lines(r)) if (s.startsWith(head) && s.length() >= 12 && s.matches("[0-9A-F]+")) {
            long m = Long.parseLong(s.substring(4, 12), 16);
            for (int i = 0; i < 32; i++) if ((m >> (31 - i) & 1) == 1) out.add(base + i + 1);
        }
        return out;
    }
    static Float number(String r) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2}\\.\\d+)").matcher(r);
        return m.find() ? Float.valueOf(m.group(1)) : null;
    }
    static Float decode(int pid, String r) {
        String head = String.format(Locale.US, "41%02X", pid);
        int need = pid == RPM || pid == 0x42 ? 8 : 6;
        for (String s : lines(r)) {
            if (!s.startsWith(head) || s.length() < need || !s.matches("[0-9A-F]+")) continue;
            int a = hex(s, 4), b = need == 8 ? hex(s, 6) : 0;
            switch (pid) {
                case RPM: return (a * 256 + b) / 4f;
                case 0x42: return (a * 256 + b) / 1000f;
                case SPEED: return (float) a;
                case COOLANT: case INTAKE: case OIL: return a - 40f;
                case LOAD: case THROTTLE: case FUEL: return a * 100f / 255f;
            }
        }
        return null;
    }
    /** Adds trouble codes to out. Returns false when part of the answer is missing. */
    static boolean parseCodes(String r, String head, boolean can, List<String> out) {
        boolean ok = true;
        StringBuilder multi = null;
        List<String> frames = new ArrayList<>();
        for (String s : lines(r)) {
            if (s.length() > 2 && s.charAt(1) == ':') {
                if (s.charAt(0) == '0') { if (multi != null) frames.add(multi.toString()); multi = new StringBuilder(); }
                if (multi != null) multi.append(s.substring(2)); else ok = false;
            } else if (s.startsWith(head)) frames.add(s);
        }
        if (multi != null) frames.add(multi.toString());
        for (String s : frames) {
            if (!s.startsWith(head) || !s.matches("[0-9A-F]+")) { ok = false; continue; }
            int i = 2, count = Integer.MAX_VALUE;
            if (can) { if (s.length() < 4) { ok = false; continue; } count = hex(s, 2); i = 4; }
            int n = 0;
            for (; n < count && i + 4 <= s.length(); n++, i += 4) {
                int v = Integer.parseInt(s.substring(i, i + 4), 16);
                if (v == 0) continue;
                String code = "PCBU".charAt(v >> 14) + String.format(Locale.US, "%X%03X", v >> 12 & 3, v & 0xFFF);
                if (!out.contains(code)) out.add(code);
            }
            if (can && n < count) ok = false;
        }
        return ok;
    }
    static String explain(String c) {
        char t = c.charAt(0);
        if (t == 'C') return "Brakes, steering or suspension";
        if (t == 'B') return "Body or airbag system";
        if (t == 'U') return "Communication between the car's computers";
        if (c.charAt(1) == '1' || c.charAt(1) == '3') return "A code specific to your car's maker";
        switch (c.charAt(2)) {
            case '0': case '1': case '2': return "Fuel and air mixture";
            case '3': return "Ignition or misfire";
            case '4': return "Exhaust and emissions";
            case '5': return "Speed, idle or electrical supply";
            case '6': return "Engine computer or its outputs";
            case '7': case '8': case '9': return "Transmission";
            default: return "Engine or hybrid system";
        }
    }
}
