# রিলিজ APK সই করা (একবারের কাজ)

Play Store-এ দিতে হলে নিজের **release keystore** লাগে। এটা হারালে ওই অ্যাপের আপডেট আর দেওয়া যাবে না, তাই ফাইল আর পাসওয়ার্ড দুটোরই ব্যাকআপ রাখো। কখনো গিটে তুলো না।

## ১. keystore বানাও (Termux-এ, একবার)
```
pkg install openjdk-17
keytool -genkeypair -v -keystore release.keystore -alias meshnet -keyalg RSA -keysize 2048 -validity 36500
```
পাসওয়ার্ড দুটো (store আর key) লিখে রাখো।

## ২. base64 করো
```
base64 -w0 release.keystore > release.keystore.b64
```

## ৩. GitHub-এ চারটা secret বসাও
repo → Settings → Secrets and variables → Actions → New repository secret:

| নাম | মান |
|---|---|
| RELEASE_KEYSTORE_BASE64 | release.keystore.b64 ফাইলের পুরো লেখা |
| RELEASE_STORE_PASSWORD | store পাসওয়ার্ড |
| RELEASE_KEY_ALIAS | meshnet |
| RELEASE_KEY_PASSWORD | key পাসওয়ার্ড |

## ৪. চালাও
Actions → **Release APK (signed)** → Run workflow। শেষে `app-release` নামে সই করা APK নামানো যাবে।

## মনে রাখার কথা
- secret না থাকলে লোকাল `assembleRelease` debug key দিয়ে সই হয়: ওটা Play Store-এর জন্য নয়।
- `isMinifyEnabled` এখনো বন্ধ। চালু করার আগে আসল ফোনে পুরো পরীক্ষা করে নিও।
