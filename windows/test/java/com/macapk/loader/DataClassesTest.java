// DataClassesTest -- the classes that hold or format data and are AOSP's (aosp_app_take.sh, DATA_TAKE),
// as an app calls them: org.json's tokener and error texts, ErrnoException's message, JobWorkItem's
// extras, MediaFormat's key sets, MacAddress and AudioFormat in a Parcel, ScanRecord, ExifInterface
// reading and saving a JPEG; the records of networks and Wi-Fi, a scan's security types, an LE scan
// filter, the providers' contracts and the playback error codes; every OsConstants constant read as an
// app reads it; and that a file whose descriptor native code was given can be deleted once its stream
// is closed.
//
//   winapk-runtime --java-test <class path> com.macapk.loader.DataClassesTest <scratch dir>
//
// Prints PASS/FAIL per check and "ALL PASSED" at the end; exits 1 on a failure.
package com.macapk.loader;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.job.JobWorkItem;
import android.bluetooth.le.ScanRecord;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.ExifInterface;
import android.media.MediaFormat;
import android.net.ConnectivityManager;
import android.net.IpPrefix;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.MacAddress;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.NetworkRequest;
import android.net.RouteInfo;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiSsid;
import android.os.Parcel;
import android.os.PersistableBundle;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

public class DataClassesTest {
    static int failures;

    static void eq(String name, Object want, Object got) {
        boolean ok = Objects.equals(want, got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + " (want " + want + ", got " + got + ")");
        if (!ok) failures++;
    }

    /** The exception `c` throws, as "Class: message", or what it returns. */
    static Object outcome(Callable<?> c) {
        try {
            return c.call();
        } catch (Throwable t) {
            return t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    static void json() throws Exception {
        JSONTokener t = new JSONTokener("a, b c");
        eq("JSONTokener.next", 'a', t.next());
        eq("JSONTokener.nextClean", ',', t.nextClean());
        eq("JSONTokener.nextTo", "b", t.nextTo('c'));
        eq("JSONTokener.dehexchar", 15, JSONTokener.dehexchar('f'));
        eq("a null name", "JSONException: Names must be non-null", outcome(() -> new JSONObject().put((String) null, 1)));
        eq("names() of an empty object", null, new JSONObject().names());
        eq("a number for an object", "JSONException: Value 1 of type java.lang.Integer cannot be converted to JSONObject",
                outcome(() -> new JSONObject("1")));
        eq("an index past the end", "JSONException: Index 3 out of range [0..0)", outcome(() -> new JSONArray().get(3)));
    }

    static void errno() throws Exception {
        ErrnoException e = new ErrnoException("open", OsConstants.ENOENT);
        eq("ErrnoException's message", "open failed: ENOENT (No such file or directory)", e.getMessage());
        eq("rethrowAsIOException", "IOException: " + e.getMessage(), outcome(() -> {
            throw e.rethrowAsIOException();
        }));
        eq("Os.strerror", "Permission denied", Os.strerror(OsConstants.EACCES));
        eq("Os.strerror of no error", "Unknown error 4000", Os.strerror(4000));
        eq("SO_REUSEADDR", 2, OsConstants.class.getField("SO_REUSEADDR").getInt(null));
        // Bionic's are calls, not numbers in a header: the first real-time signal it leaves an app, and the last.
        eq("SIGRTMIN", 41, OsConstants.class.getField("SIGRTMIN").getInt(null));
        eq("SIGRTMAX", 64, OsConstants.class.getField("SIGRTMAX").getInt(null));
        eq("SIGTERM", 15, OsConstants.class.getField("SIGTERM").getInt(null));
        eq("MAP_SHARED", 1, OsConstants.class.getField("MAP_SHARED").getInt(null));
        eq("gaiName", "EAI_NONAME", OsConstants.gaiName(OsConstants.EAI_NONAME));
        eq("WEXITSTATUS", 3, OsConstants.WEXITSTATUS(3 << 8));
        eq("WIFSIGNALED", true, OsConstants.WIFSIGNALED(9));
    }

    static void records() {
        PersistableBundle extras = new PersistableBundle();
        extras.putInt("k", 7);
        JobWorkItem item = new JobWorkItem.Builder().setIntent(new Intent("a.b.C")).setExtras(extras).build();
        Parcel p = Parcel.obtain();
        item.writeToParcel(p, 0);
        MacAddress mac = MacAddress.fromString("02:11:22:33:44:55");
        mac.writeToParcel(p, 0);
        AudioFormat audio = new AudioFormat.Builder().setSampleRate(48000)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
        audio.writeToParcel(p, 0);
        p.setDataPosition(0);
        JobWorkItem back = JobWorkItem.CREATOR.createFromParcel(p);
        eq("JobWorkItem's extras from a Parcel", 7, back.getExtras().getInt("k"));
        eq("JobWorkItem's intent from a Parcel", "a.b.C", back.getIntent().getAction());
        eq("MacAddress from a Parcel", mac, MacAddress.CREATOR.createFromParcel(p));
        eq("AudioFormat from a Parcel", audio, AudioFormat.CREATOR.createFromParcel(p));
        eq("AudioFormat's frame size", 4, audio.getFrameSizeInBytes());
        eq("a sample rate out of range", "IllegalArgumentException: Invalid sample rate 1",
                outcome(() -> new AudioFormat.Builder().setSampleRate(1)));
        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 640, 480);
        f.setFeatureEnabled("secure-playback", true);
        eq("MediaFormat.getKeys", Set.of("mime", "width", "height"), Set.copyOf(f.getKeys()));
        eq("MediaFormat.getFeatures", Set.of("secure-playback"), Set.copyOf(f.getFeatures()));
        ScanRecord r = ScanRecord.parseFromBytes(new byte[] {2, 1, 6, 5, 9, 'n', 'a', 'm', 'e'});
        eq("ScanRecord's name", "name", r.getDeviceName());
        eq("ScanRecord's flags", 6, r.getAdvertiseFlags());
    }

    /** What `p` reads back as from a Parcel. */
    static <T extends android.os.Parcelable> T parceled(T p, android.os.Parcelable.Creator<T> creator) {
        Parcel parcel = Parcel.obtain();
        p.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        T back = creator.createFromParcel(parcel);
        parcel.recycle();
        return back;
    }

    static void networks() throws Exception {
        LinkProperties lp = new LinkProperties();
        eq("a new LinkProperties names no interface", null, lp.getInterfaceName());
        lp.setInterfaceName("wlan0");
        lp.setLinkAddresses(List.of(new LinkAddress("192.168.1.7/24")));
        lp.setDnsServers(List.of(InetAddress.getByName("192.168.1.1")));
        lp.setMtu(1500);
        lp.addRoute(new RouteInfo(new IpPrefix("0.0.0.0/0"), InetAddress.getByName("192.168.1.1"), "wlan0"));
        LinkProperties back = parceled(lp, LinkProperties.CREATOR);
        eq("LinkProperties in a Parcel", lp, back);
        eq("its default route", true, back.getRoutes().get(0).isDefaultRoute());
        eq("its address", "192.168.1.7/24", back.getLinkAddresses().get(0).toString());
        eq("IpPrefix masks the host's bits", "10.1.0.0/16", new IpPrefix("10.1.2.3/16").toString());
        eq("IpPrefix.contains", true, new IpPrefix("10.1.0.0/16").contains(InetAddress.getByName("10.1.9.9")));
        LinkProperties host = new android.net.ConnectivityManager().getLinkProperties(null);
        eq("the host network's LinkProperties in a Parcel", host, host == null ? null
                : parceled(host, LinkProperties.CREATOR));
    }

    static void wifi() {
        WifiInfo w = new WifiInfo();
        eq("a WifiInfo with no SSID", "<unknown ssid>", w.getSSID());
        w.setSSID(WifiSsid.fromUtf8Text("Home"));
        eq("the SSID in quotes", "\"Home\"", w.getSSID());
        eq("the redacted MAC", "02:00:00:00:00:00", w.getMacAddress());

        android.net.wifi.ScanResult s = new android.net.wifi.ScanResult();
        s.setWifiSsid(WifiSsid.fromUtf8Text("Home"));
        s.BSSID = "00:11:22:33:44:55";
        s.frequency = 5180;
        s.capabilities = "[WPA2-PSK-CCMP][RSN-PSK+SAE-CCMP][ESS]";
        s.informationElements = new android.net.wifi.ScanResult.InformationElement[0];
        eq("ScanResult.SSID", "Home", s.SSID);
        eq("getSecurityTypes", Arrays.toString(new int[] {WifiInfo.SECURITY_TYPE_PSK, WifiInfo.SECURITY_TYPE_SAE}),
                Arrays.toString(s.getSecurityTypes()));
        android.net.wifi.ScanResult back = parceled(s, android.net.wifi.ScanResult.CREATOR);
        eq("ScanResult in a Parcel", s.SSID + s.BSSID + s.frequency, back.SSID + back.BSSID + back.frequency);

        WifiConfiguration c = new WifiConfiguration();
        c.SSID = "\"Home\"";
        c.setSecurityParams(WifiConfiguration.SECURITY_TYPE_PSK);
        c.preSharedKey = "\"password\"";
        WifiConfiguration copy = parceled(c, WifiConfiguration.CREATOR);
        eq("WifiConfiguration in a Parcel", c.SSID + c.preSharedKey, copy.SSID + copy.preSharedKey);
        eq("its key management", true, copy.allowedKeyManagement.get(WifiConfiguration.KeyMgmt.WPA_PSK));
    }

    static void scanFilter() {
        eq("a filter on a static random address", "C0:11:22:33:44:55", new android.bluetooth.le.ScanFilter.Builder()
                .setDeviceAddress("C0:11:22:33:44:55").build().getDeviceAddress());
        eq("a filter on a bad address", "IllegalArgumentException: invalid device address x",
                outcome(() -> new android.bluetooth.le.ScanFilter.Builder().setDeviceAddress("x")));
    }

    static void contracts() {
        eq("Phone.TYPE_CUSTOM", 0, android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_CUSTOM);
        eq("Contacts.CONTENT_URI", "content://com.android.contacts/contacts",
                android.provider.ContactsContract.Contacts.CONTENT_URI.toString());
        eq("Events.CONTENT_URI", "content://com.android.calendar/events",
                android.provider.CalendarContract.Events.CONTENT_URI.toString());
        eq("Calls.CONTENT_URI", "content://call_log/calls", android.provider.CallLog.Calls.CONTENT_URI.toString());
        android.media.metrics.PlaybackErrorEvent e = new android.media.metrics.PlaybackErrorEvent.Builder()
                .setErrorCode(android.media.metrics.PlaybackErrorEvent.ERROR_DECODER_INIT_FAILED)
                .setException(new IOException("x")).build();
        eq("PlaybackErrorEvent in a Parcel", e,
                parceled(e, android.media.metrics.PlaybackErrorEvent.CREATOR));
        eq("ERROR_DECODER_INIT_FAILED", 13, e.getErrorCode());
    }

    static void capabilities() throws Exception {
        NetworkCapabilities nc = new NetworkCapabilities();
        eq("a new NetworkCapabilities has no transport", false, nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI));
        eq("it is not restricted", true, nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED));
        nc.addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        nc.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        nc.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VCN_MANAGED);  // a Builder's request asks for it
        nc.setLinkDownstreamBandwidthKbps(5000);
        eq("NetworkCapabilities in a Parcel", nc, parceled(nc, NetworkCapabilities.CREATOR));
        NetworkRequest wifi = new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build();
        eq("a request for Wi-Fi takes it", true, wifi.canBeSatisfiedBy(nc));
        NetworkRequest cell = new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR).build();
        eq("a request for a mobile network does not", false, cell.canBeSatisfiedBy(nc));
        NetworkInfo info = ConnectivityManager.networkInfo(ConnectivityManager.TYPE_ETHERNET, true);
        eq("an Ethernet NetworkInfo's name", "ETHERNET", info.getTypeName());
        eq("it is connected", true, info.isConnected() && info.isAvailable());
        NetworkInfo down = parceled(ConnectivityManager.networkInfo(ConnectivityManager.TYPE_WIFI, false),
                NetworkInfo.CREATOR);
        eq("a NetworkInfo down, in a Parcel", NetworkInfo.State.DISCONNECTED, down.getState());
        ConnectivityManager cm = new ConnectivityManager();
        NetworkInfo active = cm.getActiveNetworkInfo();
        NetworkCapabilities host = cm.getNetworkCapabilities(cm.getActiveNetwork());
        eq("the host network has the Internet", active != null,
                host != null && host.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET));
        android.net.nsd.NsdServiceInfo nsd = new android.net.nsd.NsdServiceInfo("printer", "_ipp._tcp");
        nsd.setAttribute("rp", "queue");
        nsd.setHost(InetAddress.getByName("192.168.1.9"));
        eq("NsdServiceInfo's address in a Parcel", InetAddress.getByName("192.168.1.9"),
                parceled(nsd, android.net.nsd.NsdServiceInfo.CREATOR).getHost());
    }

    static NetworkRequest over(int transport) {
        return new NetworkRequest.Builder().addTransportType(transport).build();
    }

    /** Which requests the PC's network answers, and what a request it does not answer hears. */
    static void networkRequests() throws Exception {
        NetworkCapabilities cable = new NetworkCapabilities();
        cable.addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET);
        cable.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VCN_MANAGED);
        eq("a cable answers for Ethernet", true,
                ConnectivityManager.satisfies(over(NetworkCapabilities.TRANSPORT_ETHERNET), cable));
        eq("a cable answers for Wi-Fi", true,
                ConnectivityManager.satisfies(over(NetworkCapabilities.TRANSPORT_WIFI), cable));
        eq("a cable is no mobile network", false,
                ConnectivityManager.satisfies(over(NetworkCapabilities.TRANSPORT_CELLULAR), cable));
        eq("nor unmetered when it is not said to be", false, ConnectivityManager.satisfies(new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED).build(), cable));
        NetworkCapabilities mobile = new NetworkCapabilities(cable);
        mobile.removeTransportType(NetworkCapabilities.TRANSPORT_ETHERNET);
        mobile.addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR);
        eq("mobile data does not answer for Wi-Fi", false,
                ConnectivityManager.satisfies(over(NetworkCapabilities.TRANSPORT_WIFI), mobile));

        ConnectivityManager cm = new ConnectivityManager();
        NetworkCapabilities host = cm.getNetworkCapabilities(cm.getActiveNetwork());
        eq("a timeout of 0", "IllegalArgumentException: Non-positive timeoutMs: 0", outcome(() -> {
            cm.requestNetwork(over(NetworkCapabilities.TRANSPORT_WIFI), new ConnectivityManager.NetworkCallback(), 0);
            return null;
        }));
        if (host == null || host.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return;
        java.util.concurrent.BlockingQueue<String> heard = new java.util.concurrent.LinkedBlockingQueue<>();
        cm.requestNetwork(over(NetworkCapabilities.TRANSPORT_CELLULAR), told(heard), 300);
        eq("a request for mobile data, timed out", "unavailable", heard.poll(5, java.util.concurrent.TimeUnit.SECONDS));
        cm.requestNetwork(over(NetworkCapabilities.TRANSPORT_WIFI), told(heard), 300);
        eq("a request for Wi-Fi", "available", heard.poll(5, java.util.concurrent.TimeUnit.SECONDS));
        eq("and nothing more", null, heard.poll(1, java.util.concurrent.TimeUnit.SECONDS));
    }

    static ConnectivityManager.NetworkCallback told(java.util.Queue<String> heard) {
        return new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(android.net.Network n) { heard.add("available"); }
            @Override public void onUnavailable() { heard.add("unavailable"); }
            @Override public void onLost(android.net.Network n) { heard.add("lost"); }
        };
    }

    static void requests() {
        android.location.Location l = new android.location.Location("gps");
        l.setLatitude(31.5);
        l.setLongitude(35.25);
        l.setElapsedRealtimeNanos(61_002_000_000L);
        eq("Location in a Parcel", l, parceled(l, android.location.Location.CREATOR));
        eq("Location.toString", true, l.toString().startsWith("Location[gps 31.500000,35.250000"));
        eq("its age as Android writes it", true, l.toString().contains("et=+1m1s2ms"));

        android.app.NotificationChannel c = new android.app.NotificationChannel("id", "name",
                android.app.NotificationManager.IMPORTANCE_HIGH);
        c.setShowBadge(false);
        eq("NotificationChannel in a Parcel", c, parceled(c, android.app.NotificationChannel.CREATOR));
        eq("NotificationChannel.toString", true, c.toString().contains("mImportance=4"));

        android.content.ComponentName service = new android.content.ComponentName("a.b", "a.b.Job");
        android.app.job.JobInfo job = new android.app.job.JobInfo.Builder(7, service)
                .setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_UNMETERED).build();
        eq("JobInfo in a Parcel", job, parceled(job, android.app.job.JobInfo.CREATOR));
        eq("its network is an unmetered one", true, job.getRequiredNetwork()
                .hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED));
        eq("a periodic job with a deadline", "IllegalArgumentException: Can't call setOverrideDeadline() on a periodic job.",
                outcome(() -> new android.app.job.JobInfo.Builder(8, service).setPeriodic(900_000)
                        .setOverrideDeadline(1).build()));

        android.media.MediaMetadata m = new android.media.MediaMetadata.Builder()
                .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, "t")
                .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, 5).build();
        eq("MediaMetadata in a Parcel", m, parceled(m, android.media.MediaMetadata.CREATOR));
        eq("a value of the wrong type", true, String.valueOf(outcome(() -> new android.media.MediaMetadata.Builder()
                .putLong(android.media.MediaMetadata.METADATA_KEY_TITLE, 1))).startsWith("IllegalArgumentException"));

        android.app.blob.BlobHandle blob = android.app.blob.BlobHandle.createWithSha256(new byte[32], "l", 0, "t");
        eq("BlobHandle, a class Win.apk had not, in a Parcel", blob,
                parceled(blob, android.app.blob.BlobHandle.CREATOR));
    }

    static void extenders() {
        PendingIntent none = null;
        Notification.Action reply = new Notification.Action.Builder(1, "Reply", none)
                .extend(new Notification.Action.WearableExtender().setConfirmLabel("Sure?")).build();
        eq("an action's WearableExtender", "Sure?", new Notification.Action.WearableExtender(reply)
                .getConfirmLabel().toString());
        Notification.Builder b = new Notification.Builder(null, "c");
        b.extend(new Notification.WearableExtender().setBridgeTag("tag").addAction(reply));
        Notification.WearableExtender back = new Notification.WearableExtender(b.build());
        eq("a notification's WearableExtender", "tag Reply",
                back.getBridgeTag() + " " + back.getActions().get(0).title);
        Notification car = new Notification.Builder(null, "c").extend(new Notification.CarExtender().setColor(5)
                .setUnreadConversation(new Notification.CarExtender.Builder("Dana").addMessage("hi").build())).build();
        eq("a CarExtender's conversation", "hi",
                new Notification.CarExtender(car).getUnreadConversation().getMessages()[0]);
    }

    static void saxElements() throws Exception {
        android.sax.RootElement root = new android.sax.RootElement("feed");
        StringBuilder titles = new StringBuilder();
        root.getChild("entry").getChild("title").setEndTextElementListener(t -> titles.append(t).append(';'));
        android.util.Xml.parse("<feed><title>no</title><entry><title>a</title></entry><entry><title>b</title></entry></feed>",
                root.getContentHandler());
        eq("android.sax reads each entry's title", "a;b;", titles.toString());
    }

    /** The smallest file ExifInterface takes as a JPEG: SOI, a JFIF segment, SOS and EOI. */
    static byte[] jpeg() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (int v : new int[] {0xff, 0xd8, 0xff, 0xe0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1, 0, 0, 1, 0, 1, 0, 0,
                0xff, 0xda, 0, 8, 1, 1, 0, 0, 0x3f, 0, 0x55, 0xff, 0xd9}) {
            b.write(v);
        }
        return b.toByteArray();
    }

    static void files(File dir) throws Exception {
        dir.mkdirs();
        File photo = new File(dir, "photo.jpg");
        Files.write(photo.toPath(), jpeg());
        ExifInterface exif = new ExifInterface(photo.getPath());
        eq("no orientation yet", 0, exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0));
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, "6");
        exif.setAttribute(ExifInterface.TAG_MAKE, "Win.apk");
        exif.saveAttributes();
        ExifInterface again = new ExifInterface(photo.getPath());
        eq("the orientation saved", 6, again.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0));
        eq("the maker saved", "Win.apk", again.getAttribute(ExifInterface.TAG_MAKE));
        eq("the photo deletes after its tags were read", true, photo.delete());

        File plain = new File(dir, "plain.bin");
        Files.write(plain.toPath(), new byte[8]);
        try (FileInputStream in = new FileInputStream(plain)) {
            eq("lseek on a stream's descriptor", 8L, Os.lseek(in.getFD(), 0, OsConstants.SEEK_END));
        }
        // Through libcore's own Os, BlockGuardOs around Win.apk's Linux, as reflection reaches it.
        java.io.FileDescriptor fd = libcore.io.Libcore.os.open(plain.getPath(), OsConstants.O_RDONLY, 0);
        eq("Libcore.os.open", true, fd.valid());
        libcore.io.Libcore.os.close(fd);
        eq("the file deletes once its stream is closed", true, plain.delete());
    }

    public static void main(String[] args) throws Exception {
        json();
        errno();
        records();
        networks();
        wifi();
        scanFilter();
        contracts();
        capabilities();
        networkRequests();
        requests();
        extenders();
        saxElements();
        files(new File(args[0]));
        System.out.println(failures == 0 ? "ALL PASSED" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
