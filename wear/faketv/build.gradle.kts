plugins { id("org.jetbrains.kotlin.jvm"); application }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
application { mainClass.set("FakeTvKt") }
dependencies {
    implementation(project(":protocol"))
    implementation("com.squareup.okhttp3:mockwebserver3:5.5.0")
}
