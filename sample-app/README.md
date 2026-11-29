# sample-app

A tiny chat + SOS + contact-card app on top of `android-kit`.

**How to put it into an app:** follow `docs/SETUP.bn.md` (jar + the android-kit sources + manifest). In short: add the jar and
`com.google.android.gms:play-services-nearby:19.3.0`, copy `android-kit/src/main/java` and this folder's `src/main` into one Android
project, minSdk 24, compileSdk 34. Two phones, two different ids, grant permissions, press Start.

Status: written, not yet run on a real phone. QR codes are not included (use "Share my card" / paste). For a real app also use MeshService.
