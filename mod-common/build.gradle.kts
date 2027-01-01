plugins {
    base
    id("publish-conventions")
}

val sources = tasks.register<Jar>("sourcesJar") {
    from("src/main/java")
}

interface Archives {
    @get:Inject
    val archives: ArchiveOperations
}

val publishJar = tasks.register<Jar>("publishJar") {
    archiveClassifier = "publish"
    val archives = objects.newInstance<Archives>().archives
    from(sources.flatMap { it.archiveFile }.map { archives.zipTree(it) }) {
        exclude("io/canvasmc/amethyst/mod/common/mixin/**")
        exclude("io/canvasmc/amethyst/mod/common/ModSources.java")
    }
}

tasks.assemble {
    dependsOn(sources)
}

publishing {
    publications {
        register<MavenPublication>("maven") {
            artifact(publishJar) {
                classifier = null
            }
        }
    }
}
