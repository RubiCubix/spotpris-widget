plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android { namespace = "se.spotpris.widget"; compileSdk = 35
 defaultConfig { applicationId = "se.spotpris.widget"; minSdk = 26; targetSdk = 35; versionCode = 2; versionName = "1.1" }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("androidx.work:work-runtime-ktx:2.10.1"); testImplementation("junit:junit:4.13.2") }
