# MeshNet: আমার অ্যাপে বসানোর পুরো ধাপ (লাইসেন্স ছাড়া, সহজ)

নিজের অ্যাপে লাইসেন্স লাগে না। লাইসেন্স শুধু ক্রেতাদের জন্য।
দ্রষ্টব্য: Android অংশ (`android-kit`) এখনো আসল ফোনে পরীক্ষা হয়নি। প্রথমে দুটো ফোনে চালিয়ে দেখো।

## ধাপ ১ (সুপারিশ): Gradle দিয়ে, যাতে ইঞ্জিন আপডেটে অ্যাপে অটো আসে

একটা লাইনেই ইঞ্জিন (core + kit) আর Android অংশ (`MeshNet`, `MeshService` ইত্যাদি) একসাথে আসে। jar বা সোর্স কপি লাগে না।

**ক) একবার, token বানাও:** GitHub → প্রোফাইল ছবি → Settings → Developer settings → Personal access tokens → Tokens (classic) → Generate new token (classic)। শুধু **read:packages** টিক দাও। কপি করে রাখো (একবারই দেখাবে)।

**খ) অ্যাপের GitHub রিপোতে secret:** Settings → Secrets and variables → Actions → New repository secret → নাম `GH_PACKAGES_TOKEN`, মান ঐ token।

**গ) অ্যাপের `build.gradle` (`settings.gradle`-এ `dependencyResolutionManagement` থাকলে `repositories` অংশ ওখানে):**
```
repositories {
    google()
    mavenCentral()
    maven {
        url = uri("https://maven.pkg.github.com/herabarman0/meshnet-lite")
        credentials {
            username = "herabarman0"
            password = System.getenv("GH_PACKAGES_TOKEN")
        }
    }
}
dependencies {
    implementation "com.herabarman.meshnet:meshnet-coreengine-android:1.0.+"
}
```
`1.0.+` মানে ১.০.x-এর সর্বশেষটা। নতুন ভার্সন publish করলে অ্যাপ পরের বিল্ডে নিজে নেয়।

**ঘ) অ্যাপের workflow-এর build ধাপে:**
```
env:
  GH_PACKAGES_TOKEN: ${{ secrets.GH_PACKAGES_TOKEN }}
```

**ঙ) পুরনো jar বা কপি করা `com/herabarman/meshnet/android` ফোল্ডার থাকলে মুছে ফেলো।**

Gradle পথে permission আর `MeshService` লাইব্রেরির ভেতর থেকেই অ্যাপের Manifest-এ মিশে যায়, তাই ধাপ ৪ আলাদা করে লাগবে না। সরাসরি **ধাপ ৫ (কোড)** থেকে চলো।

নতুন ভার্সন বের করা: রিপোতে বদল পুশ করো, tests সবুজ হলে Actions → publish → Run workflow → নতুন ভার্সন (যেমন `1.0.1`)।
ক্যাশের কারণে অনেক সময় নতুনটা আসতে দেরি হয়: `./gradlew build --refresh-dependencies`।
"অটো" মানে অ্যাপ **আবার বিল্ড** হলে নতুন ইঞ্জিন ঢোকে, ইনস্টল করা অ্যাপ নিজে আপডেট হয় না।

---

## বিকল্প (Gradle না চাইলে, হাতে বসানো)

### ক) ফাইল নামাও
GitHub → রিপো `meshnet-lite` → Actions → **publish** → সবচেয়ে ওপরের সবুজ run → একদম নিচে **Artifacts** → `meshnet-jar` চাপো (zip নামবে)।
ফোনে না দেখালে ব্রাউজারে **Desktop site** চালু করো।
zip খুললে পাবে:
- `meshnet-1.0.0.jar`: ইঞ্জিন
- `meshnet-android-kit-src.zip`: Android অংশ (এটাও খুলতে হবে)

### খ) jar বসাও
1. অ্যাপের `app/libs/` ফোল্ডার বানিয়ে ভেতরে `meshnet-1.0.0.jar` রাখো।
2. `app/build.gradle`-এর `dependencies { }` ভেতরে যোগ করো:
```
implementation files('libs/meshnet-1.0.0.jar')
implementation 'com.google.android.gms:play-services-nearby:19.3.0'
```
(CodeAssist-এ Gradle ছাড়া হলে শুধু jar `libs`-এ রাখলেই হয়।)
3. সেটিং: minSdk 24, compileSdk 34 বা বেশি, Java 8 বা বেশি।

### গ) Android সোর্স কপি করো
`meshnet-android-kit-src.zip` খুলে ভেতরের `java/com/herabarman/meshnet/android/` ফোল্ডারটা কপি করে বসাও এখানে:
```
app/src/main/java/com/herabarman/meshnet/android/
```
প্যাকেজের নাম বা ফোল্ডার বদলাবে না।

## ধাপ ৪: AndroidManifest.xml (শুধু হাতে বসানোর পথে লাগে)
`<manifest>`-এর ভেতরে (`<application>`-এর বাইরে):
```xml
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION"/>
<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION"/>
<uses-permission android:name="android.permission.WAKE_LOCK"/>
<uses-permission android:name="android.permission.CHANGE_WIFI_MULTICAST_STATE"/>
<uses-permission android:name="android.permission.BLUETOOTH" android:maxSdkVersion="30"/>
<uses-permission android:name="android.permission.BLUETOOTH_ADMIN" android:maxSdkVersion="30"/>
<uses-permission android:name="android.permission.BLUETOOTH_SCAN" android:usesPermissionFlags="neverForLocation"/>
<uses-permission android:name="android.permission.BLUETOOTH_ADVERTISE"/>
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT"/>
<uses-permission android:name="android.permission.NEARBY_WIFI_DEVICES" android:usesPermissionFlags="neverForLocation"/>
<uses-permission android:name="android.permission.ACCESS_WIFI_STATE"/>
<uses-permission android:name="android.permission.CHANGE_WIFI_STATE"/>
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE"/>
<uses-permission android:name="android.permission.INTERNET"/>
<uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE"/>
<uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
```
`<application>`-এর ভেতরে:
```xml
<service android:name="com.herabarman.meshnet.android.MeshService"
         android:foregroundServiceType="connectedDevice" android:exported="false"/>
```

## ধাপ ৫: সবচেয়ে ছোট কাজের কোড (MainActivity)
```java
import com.herabarman.meshnet.android.MeshNet;
import com.herabarman.meshnet.kit.MeshClient;

public class MainActivity extends Activity {
    private MeshNet mesh;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // অনুমতি চাও (ব্লুটুথ, লোকেশন, নোটিফিকেশন)
        if (Build.VERSION.SDK_INT >= 23) requestPermissions(MeshNet.requiredPermissions(), 1);
    }

    // অনুমতি পাওয়ার পর একবার ডাকো। "me" = এই ব্যবহারকারীর আইডি (ইংরেজি অক্ষর/সংখ্যা, প্রতি ফোনে আলাদা)।
    void startMesh(String me) {
        mesh = MeshNet.start(this, me, new MeshClient.Listener() {
            @Override public void onText(String from, long id, long ts, String text) { /* মেসেজ এলো */ }
            @Override public void onBytes(String from, long id, byte[] d) { }
            @Override public void onDelivered(long id) { /* পৌঁছেছে (এক টিক) */ }
            @Override public void onFailed(long id, String why) { }
            @Override public void onSeen(long id) { /* পড়েছে */ }
            @Override public void onBlob(String from, long id, byte[] data) { /* ছবি/ফাইল এলো */ }
            @Override public void onPeers(int n) { /* কাছের ফোনের সংখ্যা */ }
        }, null, null);              // সার্ভার ছাড়া, শুধু মেশ
    }

    void send(String toUser, String text) { long id = mesh.sendText(toUser, text); }
}
```
- **আইডি:** দুজনের আইডি আলাদা হতে হবে।
- **কন্টাক্ট কার্ড:** চ্যাটের আগে একে অপরেরটা যোগ করতে হয়। নিজেরটা নাও: `mesh.client().myContactCard()`। অন্যেরটা যোগ করো: `mesh.client().addContact(text)`।
- **থ্রেড:** `Listener`-এর কলব্যাক মূল (UI) থ্রেডে আসে।

## ধাপ ৬: ছবি পাঠানো ও পাওয়া
```java
byte[] photo = ...;      // গ্যালারির ছবির বাইট
mesh.sendPhoto("bob", photo,
    com.herabarman.meshnet.core.image.ImageShrinker.Config.ultraCompactVisuallyLossless(),   // ছোট, প্রায় ১২০ KB
    new com.herabarman.meshnet.kit.PhotoSender.Callback() {
        public void onQueued(long id, com.herabarman.meshnet.core.image.ImageShrinker.Result r) { }
        public void onFailed(String why) { }
    });
```
রিসিভারে ছবি নিজে নিজে পরিষ্কার ও বড় করতে চাইলে শুরুতে `Options` দাও (শেষ আর্গুমেন্ট):
```java
MeshNet.Options opt = new MeshNet.Options();
opt.enhanceReceivedPhotos = true;
mesh = MeshNet.start(this, me, listener, null, null, opt);
```
ছবি এলে `BitmapFactory.decodeByteArray(data, 0, data.length)` দিয়ে `ImageView`-এ দেখাও।

## ধাপ ৭: ব্যাকগ্রাউন্ডে চালু রাখা
স্ক্রিন বন্ধ হলে Android কাজ থামিয়ে দেয়, তাই `MeshService` লাগে। `Application.onCreate()`-এ:
```java
MeshService.configure(ctx -> MeshNet.start(ctx, "me", listener, null, null),
    "Mesh চলছে", "কাছের ফোনের মেসেজ বহন করছে", R.drawable.ic_notification);
```
তারপর:
```java
ContextCompat.startForegroundService(this, new Intent(this, MeshService.class));
```
Xiaomi, Huawei, Samsung ফোনে ব্যাটারি ম্যানেজার তবু বন্ধ করে দেয়। ব্যবহারকারীকে অ্যাপের ব্যাটারি-অপ্টিমাইজেশন ছাড় দিতে বলো (`MeshService.batteryExemptionIntent`)।

## ধাপ ৮: পরীক্ষা (দুটো ফোনে)
1. দুই ফোনে অ্যাপ বসাও, দুজনের আইডি আলাদা দাও।
2. দুই ফোনে সব অনুমতি দাও, ব্লুটুথ ও লোকেশন চালু রাখো।
3. কন্টাক্ট কার্ড বদলাবদলি করো।
4. `onPeers` এ ১ দেখালে ফোন দুটো একে অপরকে পেয়েছে।
5. একটা মেসেজ, তারপর একটা ছবি পাঠিয়ে দেখো।

## সমস্যা হলে
- **`onPeers` ০:** ব্লুটুথ, কাছাকাছি ডিভাইস ও লোকেশনের অনুমতি দাও, দুই ফোনে ব্লুটুথ ও লোকেশন চালু রাখো।
- **মেসেজ যাচ্ছে না:** দুই ফোন একে অপরের কন্টাক্ট কার্ড যোগ করেছে কিনা দেখো।
- **বিল্ডে `MeshNet` পাচ্ছে না:** ধাপ ৩-এর ফোল্ডার ও প্যাকেজের নাম ঠিক আছে কিনা দেখো।
- **ছবির আকার ২ KB হয়:** পুরনো ভার্সনের বাগ (ঠিক করা আছে), সর্বশেষ jar নাও।
- **অন্য কিছু:** এররের লেখা পাঠাও।

## ইঞ্জিন আপডেট
Gradle পথে: নতুন ভার্সন publish করলেই হয় (ধাপ ১)। হাতে বসানো পথে: নতুন jar আর android-kit zip নামিয়ে আবার বসাও।
