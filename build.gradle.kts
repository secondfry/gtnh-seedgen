plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

val dhJar = providers.gradleProperty("dhJar").orNull?.let(::file)
    ?: throw GradleException("Supply -PdhJar=<path to the Distant Horizons Forge 1.7.10 jar>.")
if (!dhJar.isFile) throw GradleException("Distant Horizons jar not found: $dhJar")

dependencies {
    compileOnly(files(dhJar))
}
