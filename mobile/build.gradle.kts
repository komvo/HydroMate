plugins {
    id("com.android.application") version "9.3.1" apply false
    // D87: push alerts. Applied in :app only when app/google-services.json exists (kept out of Git).
    id("com.google.gms.google-services") version "4.6.0" apply false
}
