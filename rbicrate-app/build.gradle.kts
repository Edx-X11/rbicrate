// The RBI Crate desktop app and command line. Builds one runnable jar with rbicrate-core inside.
plugins {
    application
}

dependencies {
    implementation(project(":rbicrate-core"))
}

application {
    mainClass.set("xyz.etworks.rbicrate.app.Main")
}

tasks.jar {
    archiveBaseName.set("rbicrate-app")
    dependsOn(":rbicrate-core:jar")
    manifest {
        attributes(
            "Main-Class" to "xyz.etworks.rbicrate.app.Main",
            "Implementation-Title" to "RBI Crate",
            "Implementation-Version" to project.version,
            "Implementation-Vendor" to "RB Industries (E_DX)"
        )
    }
    // a fat jar: the core library's classes go in too, so `java -jar` needs nothing else
    from(configurations.runtimeClasspath.map { cp -> cp.map { if (it.isDirectory) it else zipTree(it) } })
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    exclude("META-INF/MANIFEST.MF")
    from(rootProject.file("LICENSE")) { into("META-INF") }
}
