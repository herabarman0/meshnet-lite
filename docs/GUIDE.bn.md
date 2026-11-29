# MeshNet CoreEngine: পূর্ণাঙ্গ গাইড (Manifest, পারমিশন, প্রতিটি ফাংশন)

Gradle:
```
implementation "com.herabarman.meshnet:meshnet-coreengine-android:1.0.+"
```
(`1.0.+` হলো ১.০.x-এর সর্বশেষ। ভার্সন না মিললে হুবহু `1.0.1` ইত্যাদি লেখো।)

---

# ভাগ ১: AndroidManifest.xml

## ১.১ লাইব্রেরি থেকে নিজে মিশে যায় (তোমাকে লিখতে হবে না)
| Permission | কেন লাগে |
|---|---|
| `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` | জোন নির্ণয় (প্রায় ১ কিমি ঘর), Nearby ও হারানো-ফোন সাইটিং |
| `BLUETOOTH` (API ৩০ পর্যন্ত), `BLUETOOTH_ADMIN` (API ৩০ পর্যন্ত) | পুরনো ফোনে ব্লুটুথ |
| `BLUETOOTH_SCAN` (`neverForLocation`), `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT` | Android 12+ ব্লুটুথ |
| `NEARBY_WIFI_DEVICES` (`neverForLocation`) | Android 13+ Nearby / Wi-Fi Direct / হটস্পট |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, `ACCESS_NETWORK_STATE` | Wi-Fi ও LAN চ্যানেল |
| `INTERNET` | সার্ভার/P2P (ঐচ্ছিক ফিচার) |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `POST_NOTIFICATIONS` | ব্যাকগ্রাউন্ড সার্ভিস ও তার নোটিফিকেশন |
| `WAKE_LOCK` | সার্ভিস চালু থাকার সময় CPU জাগিয়ে রাখা |
| `<service MeshService>` (`foregroundServiceType="connectedDevice"`) | ব্যাকগ্রাউন্ড মেশ |

> নতুন জিপ/ভার্সন (`1.0.1` বা তার পরে) নাও: আগেরটায় `WAKE_LOCK` আর `ACCESS_COARSE_LOCATION` বাদ ছিল।

## ১.২ কোনো ফিচার চাইলে নিজের Manifest-এ যোগ করতে হবে
| ফিচার | Permission | মন্তব্য |
|---|---|---|
| ভয়েস (Push-to-Talk) | `<uses-permission android:name="android.permission.RECORD_AUDIO"/>` | লাইব্রেরি নিজে দেয় না, কারণ ভয়েস না চাইলে অ্যাপে মাইক্রোফোনের অনুমতি থাকা উচিত না |
| অ্যাপ আপডেট মেশ থেকে (`opt.ota`) | `<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES"/>` | ব্যবহারকারীকে "অজানা অ্যাপ ইনস্টল" অনুমতি দিতে হয়, আর APK একই কী দিয়ে সই করা হতে হবে |

## ১.৩ ঐচ্ছিক: `uses-feature` (এগুলো না দিলে Play Store কিছু ফোন বাদ দিতে পারে)
```xml
<uses-feature android:name="android.hardware.bluetooth_le" android:required="false"/>
<uses-feature android:name="android.hardware.wifi.direct" android:required="false"/>
<uses-feature android:name="android.hardware.microphone" android:required="false"/>
```

## ১.৪ যা লাগে না
`CAMERA`, `READ/WRITE_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `ACCESS_BACKGROUND_LOCATION`, `MANAGE_EXTERNAL_STORAGE`, `READ_CONTACTS`, `SYSTEM_ALERT_WINDOW`। (ছবি বাছাইয়ের জন্য Photo Picker ব্যবহার করলে কোনো স্টোরেজ অনুমতি লাগে না। QR স্ক্যান করতে চাইলে তোমার নিজের স্ক্যানারের জন্যই `CAMERA` লাগবে, ইঞ্জিনের জন্য নয়।)

## ১.৫ Manifest-এর কিছু সেটিং (ঐচ্ছিক, `app`-এ)
```xml
<application android:allowBackup="false" ...>
```
`allowBackup="false"` দাও, নইলে ব্যাকআপ থেকে ফেরালে পুরনো পরিচয়-কী ও ডেটাবেস অন্য ফোনে ঢুকে ঝামেলা হতে পারে।

---

# ভাগ ২: রানটাইম অনুমতি (ব্যবহারকারীকে জিজ্ঞেস করা)

## ২.১ কোনটা কখন
| অনুমতি | কোন Android-এ | কে চায় |
|---|---|---|
| `ACCESS_FINE_LOCATION` **ও** `ACCESS_COARSE_LOCATION` | সব | `MeshNet.requiredPermissions()` |
| `BLUETOOTH_SCAN`, `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT` | ১২ (API 31)+ | `MeshNet.requiredPermissions()` |
| `NEARBY_WIFI_DEVICES` | ১৩ (API 33)+ | `MeshNet.requiredPermissions()` |
| `POST_NOTIFICATIONS` | ১৩+ | তুমি নিজে চাইবে |
| `RECORD_AUDIO` | সব | `VoiceKit.permissions()` |

**Android 12-এ ফাইন লোকেশন একা চাইলে সিস্টেম অনুরোধ বাতিল করে দেয়, তাই ফাইন ও কোর্স একসাথে চাইতে হয়।** `requiredPermissions()` ভার্সন `1.0.1` থেকে দুটোই দেয়।

## ২.২ চাওয়ার কোড (Activity-তে)
```java
private static final int REQ = 100;

void askPermissions() {
    List<String> need = new ArrayList<>(Arrays.asList(MeshNet.requiredPermissions()));
    if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS);
    // ভয়েস চাইলে: need.addAll(Arrays.asList(VoiceKit.permissions()));

    List<String> missing = new ArrayList<>();
    for (String p : need)
        if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) missing.add(p);

    if (missing.isEmpty()) startMeshNow();
    else ActivityCompat.requestPermissions(this, missing.toArray(new String[0]), REQ);
}

@Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
    super.onRequestPermissionsResult(code, perms, results);
    if (code != REQ) return;
    boolean ok = true;
    for (int r : results) if (r != PackageManager.PERMISSION_GRANTED) ok = false;
    if (ok) startMeshNow(); else { /* বোঝাও কেন লাগে; "সেটিংসে যাও" বোতাম দাও */ }
}
```

## ২.৩ জরুরি নিয়ম
- **মেশ বা সার্ভিস চালুর আগে অনুমতি নাও।** Android 14-এ `connectedDevice` সার্ভিস অনুমতি ছাড়া চালালে ক্র্যাশ করতে পারে।
- লোকেশন না দিলে জোন নির্ণয় হয় না (মেশ "unlocated" জোনে চলে)। লোকেশন অনুমতি আবশ্যিক ধরো।
- ব্লুটুথ/Nearby অনুমতি ছাড়া কোনো ফোন খুঁজে পাওয়া যায় না।
- `MeshNet.start` চলার সময় লোকেশন অনুমতি না থাকলে লোকেশন ফিডার শুরু হয় না। পরে অনুমতি পেলে `mesh.restartLocation();` ডাকো।
- Android 12+ এ ব্যাকগ্রাউন্ড থেকে সার্ভিস নতুন করে শুরু করা সিস্টেম আটকাতে পারে (সিস্টেম মেরে ফেলার পর `START_STICKY` সবসময় ফেরাতে পারে না)। আসল ফোনে পরীক্ষা বাকি।
- ব্যবহারকারীকে বলো: ব্লুটুথ আর লোকেশন (সিস্টেম সুইচ) চালু রাখতে হবে।

## ২.৪ ব্যাটারি-অপ্টিমাইজেশন ছাড়
Xiaomi, Huawei, Samsung ফোন ব্যাকগ্রাউন্ড সার্ভিস বন্ধ করে দেয়। ব্যবহারকারীকে এই ডায়ালগ দেখাও:
```java
startActivity(MeshService.batteryExemptionIntent(this));
```
(আসল ফোনে এখনো পরীক্ষা হয়নি, প্রস্তুতকারকভেদে আচরণ আলাদা হতে পারে।)

---

# ভাগ ৩: চালু করা ও বন্ধ করা

## ৩.১ সবচেয়ে সহজ: Activity থেকেই
```java
MeshNet mesh = MeshNet.start(ctx, "me", listener, null, null);
```
| প্যারামিটার | মানে |
|---|---|
| `ctx` | Context (ভেতরে `getApplicationContext()` নেয়) |
| `userId` | এই ব্যবহারকারীর আইডি, যেকোনো স্ট্রিং (`"70121"`, `"rahim"`)। দুই ফোনে আলাদা। ঠিক করে একবারেই রাখো, বদলালে পরিচয় বদলে যায় |
| `listener` | `MeshClient.Listener` (ভাগ ৪) |
| `serverUrl` | ইন্টারনেট ব্রিজের ঠিকানা, নইলে `null` (শুধু রেডিও মেশ) |
| `token` | ব্রিজের টোকেন, নইলে `null` |
| শেষে `Options opt` (ঐচ্ছিক) | ঐচ্ছিক ফিচার (ভাগ ১১) |

- `start` অবশ্যই **মূল (main) থ্রেডে বা যেকোনো থ্রেডে ডাকা যায়**, তবে অনুমতি পাওয়ার **পরে**।
- ভেতরে নিজে বানায়: SQLite স্টোরেজ (`meshkit.db`), Nearby রেডিও, লোকেশন ফিডার, ব্যাটারি ফিডার।
- রিটার্ন `MeshNet` অবজেক্ট। এটাকে ক্ল্যাসের ফিল্ডে রাখো।

## ৩.২ ব্যাকগ্রাউন্ডে চালু রাখা (সুপারিশ)
স্ক্রিন বন্ধ হলে Android Activity-র কাজ থামিয়ে দেয়, তাই মেশ `MeshService`-এর ভেতরে চালাও।

**`Application` ক্লাসের `onCreate()`-এ (একবার):**
```java
public class MyApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        MeshService.configure(
            ctx -> MeshNet.start(ctx, "me", new MyListener(ctx), null, null, buildOptions()),
            "Mesh চলছে",                      // নোটিফিকেশনের শিরোনাম
            "কাছের ফোনের মেসেজ বহন করছে",     // নোটিফিকেশনের লেখা
            R.drawable.ic_notification);      // ছোট আইকন (সাদা-স্বচ্ছ হলে ভালো)
    }
}
```
`AndroidManifest.xml`-এ `<application android:name=".MyApp" ...>` দিতে ভুলো না।

**অনুমতি পাওয়ার পর সার্ভিস চালাও:**
```java
ContextCompat.startForegroundService(this, new Intent(this, MeshService.class));
```

**সার্ভিসের মেশটা ধরতে (Activity থেকে):**
```java
MeshNet mesh = MeshService.mesh();     // সার্ভিস না উঠলে null
if (mesh != null) mesh.sendText("bob", "হ্যালো");
```
**বন্ধ করতে:** `stopService(new Intent(this, MeshService.class));` (এতে ভেতরে `mesh.stop()` চলে)।

কী করে: নোটিফিকেশন দেখায়, `PARTIAL_WAKE_LOCK` ধরে, `START_STICKY` (সিস্টেম মেরে ফেললে আবার তোলে)।

> সার্ভিসের `Listener` কলব্যাকগুলো মূল থ্রেডে আসে, তবে Activity বন্ধ থাকলে UI নেই। তাই মেসেজ ডেটাবেসে বা নোটিফিকেশনে সংরক্ষণ করার কোড `Listener`-এ রাখো, Activity-তে নয়।

## ৩.৩ বন্ধ করা
```java
mesh.stop();
```

---

# ভাগ ৪: `MeshClient.Listener` (আসা ঘটনা ধরা)
সব কলব্যাক **মূল (UI) থ্রেডে** আসে।

```java
new MeshClient.Listener() {
    // অবশ্যই লাগবে (৫টা):
    public void onText(String fromUser, long localId, long timestamp, String text) { }
    public void onBytes(String fromUser, long localId, byte[] data) { }
    public void onDelivered(long localId) { }
    public void onFailed(long localId, String reason) { }
    public void onSeen(long localId) { }

    // ঐচ্ছিক (না লিখলেও চলে):
    public void onBlob(String fromUser, long blobId, byte[] data) { }
    public void onBlobProgress(long blobId, int delivered, int total) { }
    public void onLargeProgress(long localId, int chunksDone, int chunksTotal) { }
    public void onLargeFailed(long localId, String reason, int missingChunks) { }
    public void onPeers(int count) { }
    public void onZone(int zone, String geohash) { }
    public void onKeyChanged(String user, String pinnedFingerprint, String offeredFingerprint) { }
    public void onKeyRevoked(String user, String fingerprint) { }
}
```
| কলব্যাক | কখন আসে | কী করবে |
|---|---|---|
| `onText` | টেক্সট এলো | `(fromUser, localId)` জোড়া অনন্য। ডেটাবেসে এই জোড়া দিয়ে একই মেসেজ দ্বিতীয়বার এলে বাদ দাও |
| `onBytes` | `sendBytes` বা `sendLarge`-এর ডেটা পুরোটা এলো | `localId` একই |
| `onDelivered` | প্রাপকের ফোন পেয়েছে (এক টিক) | `sendText`-এর রিটার্ন করা `localId` মেলাও |
| `onFailed` | ২৪ ঘণ্টায়ও পৌঁছায়নি | "পাঠানো যায়নি" দেখাও, দরকারে আবার পাঠাও |
| `onSeen` | প্রাপক পড়েছে (নীল টিক) | |
| `onBlob` | `sendBlob`/`sendPhoto`-এর ডেটা পুরোটা এলো | ছবি হলে `BitmapFactory.decodeByteArray` |
| `onBlobProgress` | প্রেরকের দিকে: কত টুকরো নিশ্চিত | `delivered == total` হলে প্রাপকের কাছে সব আছে |
| `onLargeProgress` | `sendLarge`-এর প্রেরকের দিকে অগ্রগতি | |
| `onLargeFailed` | `sendLarge`-এর কোনো টুকরো পৌঁছায়নি | সংযোগ ফিরলে `retryLarge(localId)` |
| `onPeers` | কাছের সংযুক্ত ফোনের সংখ্যা বদলেছে | অবস্থা দেখানোর জন্য |
| `onZone` | জোন বদলেছে | |
| `onKeyChanged` | পরিচিত কারো কী বদলে গেছে, মেসেজ আটকে আছে | ফিঙ্গারপ্রিন্ট মিলিয়ে দেখো, বিশ্বাস হলে `acceptNewKey(user)` |
| `onKeyRevoked` | কেউ নিজের কী হারানো/চুরি ঘোষণা করেছে | তাকে নতুন কার্ড দিয়ে আবার যোগ করতে বলো |

---

# ভাগ ৫: মেসেজ পাঠানো (সব `mesh.` বা `mesh.client().` দিয়ে)

## ৫.১ টেক্সট
```java
long id = mesh.sendText("bob", "হ্যালো");
long id = mesh.sendText("bob", "জরুরি", MeshClient.PRIORITY_HIGH);
```
- রিটার্ন: `localId`। এটা দিয়ে পরে `onDelivered/onSeen/onFailed` মেলাও।
- প্রায়োরিটি: `PRIORITY_NORMAL` (চ্যাট, ডিফল্ট), `PRIORITY_HIGH` (জরুরি), `PRIORITY_BULK`। উঁচু আগে যায়, তাই চ্যাট কখনো ছবির পেছনে আটকায় না।
- প্রাপক অফলাইনে থাকলে মেসেজ রাখা হয় ও ২৪ ঘণ্টা পর্যন্ত আবার চেষ্টা হয়। অ্যাপ বন্ধ করলেও পাঠানোর লাইন ডেটাবেসে থাকে।
- প্রথমবার কারো সাথে কথা বললে কী-বিনিময় নিজে হয়, এক-দুই মুহূর্ত দেরি হতে পারে।

## ৫.২ SOS
```java
long id = mesh.sendSos("bob", "বিপদে আছি");
```
সবচেয়ে উঁচু প্রায়োরিটি, আলাদা লেন। (প্রতি প্রেরকের জন্য প্রতি মিনিটে সীমিত, যাতে কেউ জ্যাম না করতে পারে।)

## ৫.৩ ছোট বাইনারি (নিজের ডেটা)
```java
long id = mesh.sendBytes("bob", data);
long id = mesh.sendBytes("bob", data, MeshClient.PRIORITY_NORMAL);
```
প্রাপকের `onBytes`-এ আসে। নিজের কাস্টম বার্তার (লোকেশন পিন, কমান্ড ইত্যাদি) জন্য।

## ৫.৪ বড় ডেটা: `sendLarge`
```java
long id = mesh.sendLarge("bob", bigBytes);                       // ডিফল্ট প্রায়োরিটি BULK
long id = mesh.sendLarge("bob", bigBytes, MeshClient.PRIORITY_BULK);
boolean ok = mesh.retryLarge(id);                                 // শুধু যে টুকরো যায়নি সেগুলো আবার
```
- ৪ KB-র টুকরো করে, কয়েকটা একসাথে, প্রতিটার আলাদা নিশ্চয়তা।
- প্রাপকের `onBytes`-এ আসে (একই `localId`)।
- প্রেরকের দিকে `onLargeProgress`, ফেল হলে `onLargeFailed`।
- **অ্যাপ রিস্টার্টে ট্রান্সফার ধরে রাখা হয় না।**
- খালি ডেটা দিলে `IllegalArgumentException`।

## ৫.৫ ছবি/ফাইল (২ MB পর্যন্ত): `sendBlob`
```java
long blobId = mesh.sendBlob("bob", bytes);      // ১ বাইট থেকে ২ MB, নইলে IllegalArgumentException
```
- ১২ KB-র টুকরো, চ্যাট ও SOS-এর পরে, একসাথে সর্বোচ্চ ৪টা।
- প্রাপকের `onBlob`-এ আসে। প্রেরকের `onBlobProgress`-এ অগ্রগতি।
- **প্রাপকের আংশিক কপি মেমরিতে থাকে, তাই প্রাপকের অ্যাপ রিস্টার্ট হলে আবার পাঠাতে হয়।**

## ৫.৬ ছবি পাঠানো: `sendPhoto`
```java
mesh.sendPhoto("bob", photoBytes,
    ImageShrinker.Config.ultraCompactVisuallyLossless(),
    new PhotoSender.Callback() {
        public void onQueued(long id, ImageShrinker.Result r) { /* ছোট করা হয়ে গেছে, পাঠানো শুরু */ }
        public void onFailed(String why) { /* ছবি পড়া/ছোট করা যায়নি */ }
    });
```
- ছবি পড়ে, EXIF (GPS/ক্যামেরা) মুছে, ছোট করে (প্রায় ১২০ KB), `sendBlob` দিয়ে পাঠায়।
- প্রাপকের `onBlob`-এ আসে।
- গুণমানের রক্ষা: ছবি বেশি খারাপ হয়ে গেলে (SSIM ০.৮০-র নিচে) আরও ভালো মানে আবার চেষ্টা করে।

## ৫.৭ "পড়েছি" জানানো
```java
mesh.markSeen("bob", id1, id2, id3);     // bob-এর পাঠানো যে মেসেজগুলো পড়েছ তাদের localId
```
প্রেরকের `onSeen` আসে।

## ৫.৮ ব্যবহারকারী চেনানো
```java
mesh.knowUser("rahim");
```
আইডি শুধু সংখ্যা না হলে (যেমন `"rahim"`) প্রথম মেসেজ আসার আগে এটা ডাকো, নইলে মেসেজটা `"node-ab12"` নামে আসে। কাউকে মেসেজ পাঠালে নিজে হয়ে যায়।

---

# ভাগ ৬: পরিচয়, নিরাপত্তা, কন্টাক্ট কার্ড

## ৬.১ নিজের কার্ড
```java
String card = mesh.client().myContactCard();       // "meshnet://card?..." লেখা
```
এটা QR বানিয়ে দেখাও (QR লাইব্রেরি তোমার, যেমন ZXing) বা টেক্সট শেয়ার করো।

## ৬.২ অন্যের কার্ড যোগ করা
```java
MeshClient.ContactResult r = mesh.client().addContact(scannedText);
```
| ফল | মানে |
|---|---|
| `ADDED` | যোগ হলো, কী পিন হলো |
| `ALREADY_KNOWN` | আগেই ছিল, একই কী |
| `KEY_CONFLICT` | এই আইডির অন্য কী আগেই পিন করা। কিছু বদলায়নি; ফিঙ্গারপ্রিন্ট মিলিয়ে বিশ্বাস হলে `acceptNewKey` |
| `INVALID` | কার্ড ঠিক নেই |
| `REVOKED` | কার্ডের কী হারানো/চুরি ঘোষণা করা |

সামনাসামনি স্ক্যান করাই বিশ্বাসের ভিত্তি।

## ৬.৩ ফিঙ্গারপ্রিন্ট মেলানো
```java
String mine   = mesh.client().myFingerprint();
String theirs = mesh.client().fingerprintOf("bob");     // কী-বিনিময় না হলে null
```
দুজনে ফোনে/সামনে পড়ে মিলিয়ে দেখো।

## ৬.৪ কী বদলে গেলে
`onKeyChanged(user, pinned, offered)` এলে ব্যবহারকারীকে দুটো ফিঙ্গারপ্রিন্ট দেখাও। বিশ্বাস করলে:
```java
mesh.client().acceptNewKey("bob");
```
না করলে মেসেজ আটকে থাকে, ভুল কীতে যায় না।

## ৬.৫ নিজের কী বাতিল (ফোন হারালে/চুরি গেলে)
```java
byte[] doc = mesh.client().revokeMyIdentity();     // নিজের কী "আর বিশ্বাস কোরো না" ঘোষণা, মেশে ছড়ায়
```
অন্যদের `onKeyRevoked` আসে।

## ৬.৬ অন্যের কী বাতিল
```java
mesh.client().revokeContactKey("bob");
```
## ৬.৭ এনক্রিপশন (নিজে কিছু করতে হয় না)
Double Ratchet + ML-KEM-768 + X25519। কী-বিনিময় প্রথম মেসেজে নিজে হয়।

---

# ভাগ ৭: ছবি উন্নত করা (রিসিভারের দিকে)
```java
opt.enhanceReceivedPhotos = true;        // onBlob-এ আসা ছবি আপনা-আপনি বড় ও ধারালো (সর্বোচ্চ ১৯২০ px, ২ গুণ পর্যন্ত)
```
অথবা হাতে: `byte[] better = MeshNet.enhancePhoto(bytes);` (ছবি না হলে যেমন আছে তেমন ফেরত দেয়, ভয়েস-নোট বা ফাইল নষ্ট হয় না)। প্রেরণের সংকোচন বদলায় না। হারানো খুঁটিনাটি ফেরায় না।

---

# ভাগ ৮: গ্রুপ ও চ্যানেল
চালু করতে `Options`-এ listener:
```java
opt.groupListener = new Groups.Listener() {
    public void onMessage(String groupId, String author, long ts, String text, String opId) { }
    public void onReaction(String groupId, String opId, String emoji, String reactor, boolean on) { }
    public void onMembers(String groupId, Set<String> members) { }
};
```
তারপর `Groups g = mesh.groups();` (listener না দিলে `null`):
| ফাংশন | কাজ |
|---|---|
| `String id = g.createGroup("বন্ধুরা")` | বন্ধ গ্রুপ, শুধু তুমি (প্রতিষ্ঠাতা) সদস্য বদলাতে পারো |
| `String id = g.createChannel("খবর")` | খোলা চ্যানেল, আইডি জানলেই যোগ দেওয়া যায় |
| `g.joinChannel(groupId, "খবর")` | কারো দেওয়া চ্যানেল আইডিতে যোগ |
| `g.addMember(id, "bob")` | সদস্য যোগ (প্রতিষ্ঠাতা)। bob-এর সাথে আগে একবার মেসেজ/কার্ড বিনিময় হতে হবে |
| `g.removeMember(id, "bob")` | সদস্য বাদ |
| `g.post(id, "লেখা")` | গ্রুপে পাঠানো |
| `g.react(id, opId, "👍", true)` | রিঅ্যাকশন (false = সরানো) |
| `g.history(id)` | `List<Message>` আগের মেসেজ |
| `g.members(id)` | `Set<String>` |
| `g.groupIds()` | সব গ্রুপের আইডি |

---

# ভাগ ৯: জরুরি সতর্কতা (Alerts)
```java
opt.alertListener = alert -> {
    // alert.id, alert.type, alert.official, alert.authorFingerprint,
    // alert.expiresAtMs, alert.area, alert.lat, alert.lon, alert.text
};
opt.trustedAuthorities.add(authorityPublicKey);       // যাদের সতর্কতা OFFICIAL ধরা হবে (byte[] কী, অ্যাপের সাথে দাও)
```
পাঠাতে:
```java
long id = mesh.alerts().send(Alerts.WARNING, "বন্যার সতর্কতা", lat, lon, "wh0r", 6 * 3600_000L);
```
- ধরন: `Alerts.SOS`, `WARNING`, `PIN`, `INFO`।
- `area`: যে এলাকায় প্রযোজ্য তার geohash-এর শুরু ("wh0r")। ফাঁকা শুধু অফিসিয়াল কী-র জন্য।
- শেষ প্যারামিটার: কতক্ষণ বৈধ (মিলিসেকেন্ড)।
- সতর্কতা সাইন করা, জাল ধরা পড়ে। `official == true` শুধু বিশ্বস্ত কর্তৃপক্ষের হলে।

---

# ভাগ ১০: ভয়েস (Push-to-Talk)
Manifest-এ `RECORD_AUDIO` দাও (ভাগ ১.২) এবং `VoiceKit.permissions()` রানটাইমে চাও।
```java
PushToTalk ptt = VoiceKit.pushToTalk(mesh.client(), new PushToTalk.Events() {
    public void onTalkStart(String fromUser) { }        // কেউ কথা বলা শুরু করেছে
    public void onTalkEnd(String fromUser) { }          // থেমেছে
    public void onQuality(String toUser, int lossPercent) { }   // তোমার কণ্ঠ কতটা পৌঁছাচ্ছে (০–১০০% হারানো)
    public void onError(String msg) { }
});
ptt.start();            // মাইক্রোফোন ও স্পিকার প্রস্তুত
ptt.press("bob");       // বোতাম চাপলে (ধরে রাখা অবস্থায়)
ptt.release();          // ছাড়লে
ptt.stop();             // শেষ
```
- ফাংশনগুলো `synchronized`, আবার `press` চাপলে চলমান কথা চলতে থাকে।
- ফোনে অডিও ঠিক আছে কিনা পরীক্ষা: `VoiceKit.selfTest()` (মূল থ্রেডের বাইরে ডাকো, প্রায় ১ সেকেন্ড লাগে, `RECORD_AUDIO` দেওয়ার পর)। `report.toString()` ফল দেখায়।
- কোডেক: ফোনে AMR-NB কাজ করলে সেটা, নইলে ADPCM।
- Android 14+: অ্যাপ ব্যাকগ্রাউন্ডে থাকলে (স্ক্রিন বন্ধ) মাইক্রোফোন ধরতে সার্ভিসের ধরনে `microphone` লাগতে পারে। এখন সার্ভিসের ধরন `connectedDevice`, তাই ভয়েস অ্যাপ খোলা অবস্থায় ব্যবহার করো। আসল ফোনে পরীক্ষা বাকি।

---

# ভাগ ১১: ঐচ্ছিক ফিচার (`Options`)
```java
MeshNet.Options opt = new MeshNet.Options();
opt.dtn = true;
mesh = MeshNet.start(ctx, me, listener, null, null, opt);
```
সব ডিফল্টে বন্ধ।

| Option | কী করে | কখন চালাবে |
|---|---|---|
| `dtn` | পাশ দিয়ে যাওয়ার সময় অন্যের মেসেজ বহন করে পরে পৌঁছায় (ডেটা মিউল) | সংযোগ ছাড়া এলাকায় মেসেজ চালাতে |
| `maskTraffic` | প্রতিটি মেসেজ একটা মাপের বালতিতে প্যাড করে, দৈর্ঘ্যে কিছু ফাঁস হয় না | গোপনীয়তা বেশি চাইলে (ডেটা কিছু বাড়ে) |
| `adaptive` | লিংকের মান, ব্যাটারি, চলাচল দেখে রুট বাছে; দুর্বল ব্যাটারির ফোনকে রেহাই দেয়; ভিড়ের রিলে বাড়তি ট্র্যাফিক ছাঁটে। প্রতি ১৫ সেকেন্ডে ছোট বিকন যায় | ব্যাটারি ও রুটিং ভালো চাইলে (আসল ফোনে পরীক্ষা বাকি) |
| `bulk` | সরাসরি প্রতিবেশীকে ১৬ KB+ ডেটা দ্রুত পথে (Nearby ফাইল / Wi-Fi Direct TCP) | বড় ছবি/ফাইল দ্রুত চাইলে। ব্যর্থ হলে সাধারণ টুকরোতে ফিরে যায়। টেস্ট বিল্ডে আগে দেখো |
| `spill` | ভিড়ে সাধারণ রেডিও ভরে গেলে বাড়তি ফ্রেম দ্রুত পথে ঢালে। কিছু হারায় না | অনেক ফোন কাছাকাছি থাকলে |
| `spillBudgetBytesPerSec` | সাধারণ রেডিও প্রতি সেকেন্ডে কত বইতে পারে ধরা হবে (ডিফল্ট ৪০০০০) | `spill`-এর সাথে |
| `wifiChannel` | দ্বিতীয় রেডিও: একই Wi-Fi/হটস্পটে UDP চ্যানেল, জ্যাম হলে লিংক সরে যায় | দুই ফোনেই চালু; শুধু এক Wi-Fi বা হটস্পটে থাকলে কাজ করে |
| `wifiChannelPort` | ডিফল্ট ৪৭৪৭৪ | |
| `wifiDirectChannel` | Wi-Fi Direct গ্রুপ আরেকটা চ্যানেল। প্রথমবার সিস্টেম "আমন্ত্রণ" ডায়ালগ দেখাতে পারে; সংযোগে সাধারণ Wi-Fi ছেড়ে যেতে পারে | বড় ফাইলের দ্রুত লিংক |
| `wifiDirectPort` | ডিফল্ট ৪৭৪৭৫ | |
| `direct` | অনলাইন ফোনের মধ্যে সরাসরি UDP পথ (STUN + hole punching); সার্ভার ফলব্যাক | `serverUrl` দেওয়া থাকলে |
| `enhanceReceivedPhotos` | ভাগ ৭ | |
| `lostPhone`, `lostListener`, `lostCommandListener` | ভাগ ১২ | |
| `groupListener` | ভাগ ৮ | |
| `alertListener`, `trustedAuthorities` | ভাগ ৯ | |
| `miniApps`, `signedMiniApps`, `scriptPublishers` | ভাগ ১৩ | |
| `ota` | ভাগ ১৪ | |

> `bulk`, `spill`, `wifiChannel`, `wifiDirectChannel`, `adaptive`, `enhanceReceivedPhotos` আসল ফোনে এখনো পরীক্ষা হয়নি। প্রথমে টেস্ট বিল্ডে, দুটো ফোনে চালিয়ে দেখো।

---

# ভাগ ১২: হারানো ফোন খোঁজা
**প্রতিটি ইনস্টলে চালু রাখো** (যত বেশি ফোন, খুঁজে পাওয়ার সুযোগ তত বেশি):
```java
opt.lostPhone = true;
opt.lostListener = sighting -> { /* কোথাও দেখা গেছে */ };
opt.lostCommandListener = (cmd, counter) -> {
    // মালিকের সই করা নির্দেশ (প্রমাণীকরণ ইঞ্জিন নিজে করে)। কাজ অ্যাপ করবে, মূল থ্রেডে নিয়ে যেও
    // LostPhone.CMD_RING (জোরে বাজাও), CMD_LOCK (লক), CMD_WIPE (মুছে ফেলো)
};
```
**যে ফোন হারাতে পারে (আগে থেকে):**
```java
mesh.lostPhone().arm(secret);        // secret = byte[], পাসফ্রেজ থেকে বানানো (LostPhone.deriveOwnerSecret(masterSeed, "ফোনের নাম"))
mesh.lostPhone().disarm();
boolean armed = mesh.lostPhone().armed();
```
**হারানোর পর, যেকোনো ফোনে (একই secret দিয়ে):**
```java
mesh.lostPhone().search(secret);       // খোঁজা শুরু
mesh.lostPhone().sightings();          // List<Sighting> সব দেখা-পাওয়া (`lat`, `lon`, `accuracyM`, `timeMs`, `fromLostPhoneItself`)
mesh.lostPhone().searchBack(slots);    // আরও পিছনের সময়ে খোঁজা
mesh.lostPhone().sendCommand(LostPhone.CMD_RING);   // ফোনে নির্দেশ পাঠানো
mesh.lostPhone().stopSearch();
```
- ১৫ মিনিটে ঘোরা বিকন, তাই অন্যরা ট্র্যাক করতে পারে না। পাশ দিয়ে যাওয়া ফোন নিজের GPS অবস্থান সিল করে মালিকের কাছে পাঠায়।
- ব্যাটারি শেষ হওয়ার আগে ফোন শেষ অবস্থান পাঠায়।
- অচেনা ট্র্যাকার ৩+ সময়-স্লট ধরে কাছে থাকলে সতর্ক: `mesh.lostPhone().setAntiStalkingListener((peerId, slots, firstSeenMs) -> {...});`
- অবস্থানের জন্য লোকেশন অনুমতি দরকার।

---

# ভাগ ১৩: মিনি-অ্যাপ ও স্ক্রিপ্ট
```java
opt.miniApps = true;                    // মিনি-অ্যাপ হোস্ট (গেম, কুইজ, মার্কেট)
opt.signedMiniApps = true;              // সই ছাড়া বা যাচাই-অযোগ্য মিনি-অ্যাপ বাতিল
opt.scriptPublishers.add(publisherKey); // যাদের স্ক্রিপ্ট-অ্যাপ প্রতিবেশীর থেকে নেওয়া যাবে (byte[] কী)
```
`mesh.miniApps()` (`MiniAppHost`), `mesh.scripts()` (`ScriptDistributor`) দিয়ে ব্যবহার করো। সংযোগে ফ্লাড করা ফ্রেম সবসময় সই করা।

---

# ভাগ ১৪: মেশের মধ্যে অ্যাপ আপডেট (OTA)
```java
OtaSwarm.Config ota = new OtaSwarm.Config();
ota.appId = "com.তোমার.অ্যাপ";
ota.installedVersion = BuildConfig.VERSION_CODE;     // শুধু এর চেয়ে নতুন রিলিজ নেওয়া হবে
ota.trustedPublishers.add(publisherKey);              // যাদের রিলিজ গ্রহণযোগ্য (byte[] কী)
// ota.autoDownload = true (ডিফল্ট): নতুন রিলিজ দেখলেই নামানো শুরু
opt.ota = ota;
```
- আধা-নামানো আপডেট রিস্টার্টের পর আবার শুরু হয়।
- ইনস্টল: `OtaInstaller.install(ctx, apkBytes)`। Android নিঃশব্দে ইনস্টল করতে দেয় না, ব্যবহারকারী "ইনস্টল" চাপবে; Manifest-এ `REQUEST_INSTALL_PACKAGES` লাগে (ভাগ ১.২); APK আগের অ্যাপের **একই কী** দিয়ে সই করা হতে হবে। এটা আসল ফোনে পরীক্ষা হয়নি।

---

# ভাগ ১৫: ইন্টারনেট ব্রিজ (ঐচ্ছিক)
```java
mesh = MeshNet.start(ctx, me, listener, "https://তোমার-সার্ভার", () -> "টোকেন", opt);
```
সার্ভার না দিলে (`null`) শুধু রেডিও মেশ। সার্ভার দিলে মেশ না পেলে ইন্টারনেট দিয়েও যায়। সার্ভারের কোড `server/mesh-bridge.js`।

---

# ভাগ ১৬: তথ্য ও ডায়াগনস্টিক (`mesh.client().`)
| ফাংশন | রিটার্ন |
|---|---|
| `userId()` | নিজের আইডি |
| `zone()` | বর্তমান জোন নম্বর |
| `currentGeohash()` | জোনের geohash (অবস্থান না জানলে `null`) |
| `peerCount()` | সংযুক্ত প্রতিবেশীর সংখ্যা |
| `neighbors()` | প্রতিবেশীর নোড সেট |
| `linkQuality()` | প্রতিটি প্রতিবেশীর মাপা RTT ও লস |
| `sentCount()`, `receivedCount()`, `deliveredCount()` | গণনা |
| `pendingCount()` | পাঠানোর অপেক্ষায় কতটা |
| `rateLimitedCount()` | খুব দ্রুত পাঠানোর জন্য ফেলা প্যাকেট |
| `speedMps()` | ফোনের গতি (মি/সে) |
| `diagnostics()` | সব কিছুর সারাংশ টেক্সট (মেসেজের কিছু থাকে না, শুধু সংখ্যা)। বাগ রিপোর্টে কাজে লাগে |
| `bulkSent()`, `bulkFallbacks()` | দ্রুত পথে কতবার গেছে/ফিরে এসেছে |

---

# ভাগ ১৭: হাতে ঢালা ডেটা (সাধারণত লাগে না, নিজে ভেতরে ঢালে)
লোকেশন ও ব্যাটারি `MeshNet.start` নিজে ফিড করে। অন্য উৎস থেকে দিতে চাইলে:
```java
mesh.client().updateLocation(lat, lon);                 // প্রতিটি GPS ফিক্সে; জোন বদল ২০ সেকেন্ড স্থির থাকে
mesh.client().setPowerState(0.55, false);               // ব্যাটারি ০–১, চার্জে আছে কিনা
mesh.client().setBattery(0.15);                         // ২০%-এর নিচে অন্যের ফ্লাড রিলে বন্ধ, ২৫%-এ আবার চালু
```

---

# ভাগ ১৮: উন্নত এক্সটেনশন (নিজের প্রোটোকল)
```java
mesh.client().registerExt(extType, (fromNode, fromUser, payload) -> { });   // নিজের বার্তার ধরন ধরা
mesh.client().sendExt("bob", extType, payload, priority, () -> { /* পৌঁছেছে */ });
mesh.client().broadcast(kind, data);                                         // সবাইকে ফ্লাড
mesh.client().registerBroadcast(kind, (fromNode, data) -> { });
mesh.client().addNeighborObserver((node, up) -> { });                        // প্রতিবেশী যোগ/বাদ
```

---

# ভাগ ১৯: সম্পূর্ণ ন্যূনতম উদাহরণ (কপি করে চালাও)
```java
public class MainActivity extends Activity {
    private MeshNet mesh;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        askPermissions();                                     // ভাগ ২.২
    }

    void startMeshNow() {
        MeshNet.Options opt = new MeshNet.Options();
        opt.enhanceReceivedPhotos = true;
        opt.dtn = true;
        mesh = MeshNet.start(this, "me", new MeshClient.Listener() {
            public void onText(String from, long id, long ts, String text) { /* UI/ডেটাবেসে রাখো */ }
            public void onBytes(String from, long id, byte[] d) { }
            public void onDelivered(long id) { }
            public void onFailed(long id, String why) { }
            public void onSeen(long id) { }
            public void onBlob(String from, long id, byte[] data) { /* ছবি */ }
            public void onPeers(int n) { /* "কাছে n জন" */ }
        }, null, null, opt);
    }

    void send(String to, String text) { mesh.sendText(to, text); }

    @Override protected void onDestroy() {
        super.onDestroy();
        // সার্ভিসে চালালে এখানে mesh.stop() ডাকো না
    }
}
```

---

# ভাগ ২০: সমস্যা ও সমাধান
| সমস্যা | সমাধান |
|---|---|
| বিল্ডে `401` বা `Could not resolve` | `GH_PACKAGES_TOKEN` secret, token-এর `read:packages`, workflow-এর `env` দেখো |
| নতুন ভার্সন আসছে না | `--refresh-dependencies` দিয়ে বিল্ড করো |
| `onPeers` সবসময় ০ | ভাগ ২-এর সব অনুমতি দাও, ব্লুটুথ ও লোকেশন চালু রাখো, দুই ফোনেই অ্যাপ চালু |
| Android 12 লোকেশন ডায়ালগ আসে না | ফাইন ও কোর্স একসাথে চাইতে হয় (`1.0.1`-এ ঠিক) |
| সার্ভিস চালুতেই ক্র্যাশ (`SecurityException`) | `WAKE_LOCK` Manifest-এ নেই (`1.0.1`-এ ঠিক), অথবা অনুমতি ছাড়া সার্ভিস চালিয়েছ |
| Android 14-এ সার্ভিস ক্র্যাশ | ব্লুটুথ/Nearby অনুমতি পাওয়ার আগে সার্ভিস চালিয়েছ |
| মেসেজ যাচ্ছে না | দুই ফোন একে অপরের কার্ড যোগ করেছে কিনা, `onKeyChanged` এসেছে কিনা দেখো |
| স্ক্রিন বন্ধ হলে মেশ থামে | `MeshService` ব্যবহার করো আর ব্যাটারি-অপ্টিমাইজেশন ছাড় দাও |
| `LicenseException` / `Licensing` অনুপস্থিত | এই লাইট ইঞ্জিনে লাইসেন্স নেই, ওসব কোড মুছে ফেলো |
