package com.hisn.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;
import android.util.Log;
import java.io.FileDescriptor;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * A VPN that never leaves the phone. Only DNS (and well-known public DNS servers) is routed into
 * it; all other traffic uses the normal network untouched.
 */
public class HisnVpnService extends VpnService {
    static final String ACTION_STOP = "com.hisn.app.STOP";
    static final String ACTION_RELOAD = "com.hisn.app.RELOAD";

    static volatile boolean running;
    static volatile boolean alwaysOn;
    /** "Block connections without VPN" would cut the traffic that does not enter this VPN. */
    static volatile boolean lockdown;

    private static final String TAG = "Hisn";
    private static final String CHANNEL_STATUS = "status";
    private static final String CHANNEL_ALERT = "alert";
    private static final int ID_STATUS = 1;
    private static final int ID_STOPPED = 2;
    private static final int ID_REMINDER = 3;
    private static final String DNS_ADDRESS = "10.111.222.2";
    /** Cloudflare's family resolvers, which refuse adult sites themselves. */
    private static final String[] UPSTREAM = {"1.1.1.3", "1.0.0.3"};
    /** Public resolvers that apps contact directly, over plain or encrypted DNS. */
    private static final String[] CAPTURED_V4 = {
        "8.8.8.8", "8.8.4.4", "1.1.1.1", "1.0.0.1", "1.1.1.2", "1.0.0.2", "9.9.9.9",
        "149.112.112.112", "9.9.9.10", "208.67.222.222", "208.67.220.220", "94.140.14.14",
        "94.140.15.15", "94.140.14.140", "76.76.2.0", "76.76.10.0"
    };
    private static final String[] CAPTURED_V6 = {
        "2001:4860:4860::8888", "2001:4860:4860::8844", "2606:4700:4700::1111",
        "2606:4700:4700::1001", "2620:fe::fe", "2620:fe::9"
    };
    private static final int MTU = 9000;
    private static final long TICK_MS = 15 * 60 * 1000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            store.offTimer();
            handler.postDelayed(this, TICK_MS);
        }
    };
    private Store store;
    private DomainFilter filter;
    private ExecutorService workers;
    private ParcelFileDescriptor tun;
    private FileDescriptor[] wake;

    static void start(Context c) {
        c.startForegroundService(new Intent(c, HisnVpnService.class));
    }

    static void send(Context c, String action) {
        c.startService(new Intent(c, HisnVpnService.class).setAction(action));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        store = new Store(this);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL_STATUS,
            getString(R.string.channel_status), NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(CHANNEL_ALERT,
            getString(R.string.channel_alert), NotificationManager.IMPORTANCE_HIGH));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            shutDown();
            return START_NOT_STICKY;
        }
        showForeground();
        if (PrivateDns.on(this)) { // the phone filters by itself; a VPN only upsets other apps
            shutDown();
            return START_NOT_STICKY;
        }
        if (tun == null && !startFiltering()) {
            shutDown();
            alertStopped();
            return START_NOT_STICKY;
        }
        filter.setCustom(store.custom());
        if (Build.VERSION.SDK_INT >= 29) {
            alwaysOn = isAlwaysOn();
            lockdown = isLockdownEnabled();
        }
        return START_STICKY;
    }

    private void showForeground() {
        Notification n = notification(CHANNEL_STATUS, R.string.notif_on).setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID_STATUS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(ID_STATUS, n);
        }
    }

    private boolean startFiltering() {
        try {
            // After every reboot Android must be asked again, even though consent was given once.
            if (prepare(this) != null) return false; // consent was withdrawn
            if (filter == null) filter = new DomainFilter(getAssets().open("blocklist.txt"));
            tun = establish();
            if (tun == null) return false;
            wake = Os.pipe();
        } catch (IOException | ErrnoException | RuntimeException e) {
            Log.e(TAG, "Could not start the VPN", e);
            return false;
        }
        workers = new ThreadPoolExecutor(0, 32, 30, TimeUnit.SECONDS, new SynchronousQueue<>(),
            new ThreadPoolExecutor.DiscardPolicy()); // apps repeat a query that gets no answer
        FileDescriptor fd = tun.getFileDescriptor();
        FileDescriptor stop = wake[0];
        new Thread(() -> readLoop(fd, stop), "hisn-tun").start();
        running = true;
        store.resumed();
        store.setEnabled(true); // Android may start the service itself, for an always-on VPN
        getSystemService(NotificationManager.class).cancel(ID_STOPPED);
        handler.removeCallbacks(tick);
        handler.post(tick);
        return true;
    }

    private ParcelFileDescriptor establish() {
        Builder b = new Builder()
            .setSession(getString(R.string.app_name))
            .setMtu(MTU)
            .addAddress("10.111.222.1", 30)
            .addDnsServer(DNS_ADDRESS)
            .addRoute(DNS_ADDRESS, 32)
            .allowFamily(OsConstants.AF_INET)
            .allowFamily(OsConstants.AF_INET6);
        for (String ip : CAPTURED_V4) b.addRoute(ip, 32);
        if (Build.VERSION.SDK_INT >= 29) b.setMetered(false);
        b.addAddress("fd6a:7e5b:91c3::1", 126);
        for (String ip : CAPTURED_V6) b.addRoute(ip, 128);
        return b.establish();
    }

    private void readLoop(FileDescriptor fd, FileDescriptor stop) {
        StructPollfd in = new StructPollfd();
        in.fd = fd;
        in.events = (short) OsConstants.POLLIN;
        StructPollfd end = new StructPollfd();
        end.fd = stop;
        end.events = (short) OsConstants.POLLIN;
        byte[] buffer = new byte[MTU];
        try {
            while (true) {
                try {
                    Os.poll(new StructPollfd[] {in, end}, -1);
                    if (end.revents != 0) return;
                    if (in.revents == 0) continue;
                    int n = Os.read(fd, buffer, 0, buffer.length);
                    if (n > 0) handle(fd, Arrays.copyOf(buffer, n));
                } catch (ErrnoException e) {
                    if (e.errno != OsConstants.EINTR && e.errno != OsConstants.EAGAIN) throw e;
                }
            }
        } catch (ErrnoException | IOException e) {
            Log.w(TAG, "The VPN interface closed", e);
            handler.post(() -> onInterfaceLost(fd));
        }
    }

    /** Android removed the interface without taking the permission away: build it again. */
    private void onInterfaceLost(FileDescriptor fd) {
        if (tun == null || tun.getFileDescriptor() != fd) return;
        closeInterface();
        if (startFiltering()) return;
        shutDown();
        if (!GuardService.repairSoon()) alertStopped();
    }

    private void handle(FileDescriptor fd, byte[] packet) throws IOException {
        int proto = Packets.protocol(packet);
        if (proto == Packets.TCP) {
            write(fd, Packets.tcpReset(packet));
        } else if (proto == Packets.UDP && Packets.destinationPort(packet) == 53) {
            Dns.Query q = Dns.parse(Packets.udpPayload(packet));
            if (q == null) return;
            String decision = filter.decide(q.host);
            if (decision.equals(DomainFilter.BLOCK)) {
                write(fd, Packets.udpReply(packet, Dns.empty(q, Dns.NXDOMAIN)));
                if (q.type == Dns.A && filter.isAttempt(q.host)) onAttempt();
            } else {
                workers.execute(() -> write(fd, Packets.udpReply(packet, resolve(q, decision))));
            }
        }
    }

    private void onAttempt() {
        store.countBlocked();
        if (GuardService.onAttempt()) return;
        store.attemptDuringWait();
        String reason = store.reason();
        getSystemService(NotificationManager.class).notify(ID_REMINDER,
            notification(CHANNEL_ALERT, R.string.notif_reminder).setAutoCancel(true)
                .setContentText(reason.isEmpty() ? getString(R.string.notif_reminder) : reason)
                .build());
    }

    private byte[] resolve(Dns.Query q, String safeHost) {
        if (safeHost.equals(DomainFilter.FORWARD)) {
            byte[] reply = ask(q.raw);
            return reply == null ? Dns.empty(q, Dns.SERVFAIL) : reply;
        }
        if (q.type != Dns.A && q.type != Dns.AAAA) return Dns.empty(q, Dns.NOERROR);
        byte[] reply = ask(Dns.ask(q, safeHost));
        return reply == null ? Dns.empty(q, Dns.SERVFAIL) : Dns.readdress(q, reply);
    }

    private byte[] ask(byte[] query) {
        List<InetAddress> servers = new ArrayList<>();
        try {
            for (String ip : UPSTREAM) servers.add(InetAddress.getByName(ip));
        } catch (IOException e) {
            throw new AssertionError(e); // literal addresses
        }
        servers.addAll(networkDns()); // for networks that only allow their own DNS server
        byte[] buffer = new byte[MTU - 28];
        for (InetAddress server : servers) {
            try (DatagramSocket socket = new DatagramSocket()) {
                if (!protect(socket)) return null;
                socket.setSoTimeout(1500);
                socket.connect(new InetSocketAddress(server, 53));
                socket.send(new DatagramPacket(query, query.length));
                DatagramPacket p = new DatagramPacket(buffer, buffer.length);
                socket.receive(p);
                byte[] reply = Arrays.copyOf(p.getData(), p.getLength());
                if (Dns.answers(query, reply)) return reply;
            } catch (IOException | RuntimeException e) {
                Log.d(TAG, "No answer from a DNS server, trying the next one");
            }
        }
        return null;
    }

    private List<InetAddress> networkDns() {
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        List<InetAddress> found = new ArrayList<>();
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            LinkProperties l = cm.getLinkProperties(n);
            if (c == null || l == null || c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                || !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
            for (InetAddress a : l.getDnsServers()) if (a instanceof Inet4Address) found.add(a);
        }
        return found;
    }

    /** One write is one packet, so replies from several threads do not mix. */
    private void write(FileDescriptor fd, byte[] packet) {
        if (packet == null) return;
        try {
            Os.write(fd, packet, 0, packet.length);
        } catch (ErrnoException | IOException e) {
            Log.d(TAG, "Dropped a reply", e);
        }
    }

    private void shutDown() {
        closeInterface();
        alwaysOn = false;
        lockdown = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void closeInterface() {
        running = false;
        handler.removeCallbacks(tick);
        if (workers != null) workers.shutdownNow();
        try {
            if (wake != null) Os.close(wake[1]); // ends readLoop
            if (tun != null) tun.close();
        } catch (ErrnoException | IOException e) {
            Log.w(TAG, "Could not close the VPN cleanly", e);
        }
        wake = null;
        tun = null;
    }

    /** The person, or another VPN app, took the VPN away in Android's settings. */
    @Override
    public void onRevoke() {
        store.interrupted();
        shutDown();
        if (!GuardService.repairSoon()) alertStopped();
    }

    @Override
    public void onDestroy() {
        if (tun != null) shutDown();
        super.onDestroy();
    }

    private void alertStopped() {
        getSystemService(NotificationManager.class).notify(ID_STOPPED,
            notification(CHANNEL_ALERT, R.string.notif_stopped).setAutoCancel(true).build());
    }

    private Notification.Builder notification(String channel, int text) {
        return new Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(text))
            .setContentIntent(PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
    }
}
