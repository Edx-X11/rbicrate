// The .rbicrate library: packer, reader, verifier, diff and JSON. No runtime dependencies.
plugins {
    `java-library`
}

tasks.jar {
    archiveBaseName.set("rbicrate-core")
    manifest {
        attributes(
            "Implementation-Title" to "rbicrate-core",
            "Implementation-Version" to project.version,
            "Implementation-Vendor" to "RB Industries (E_DX)",
            "Automatic-Module-Name" to "xyz.etworks.rbicrate"
        )
    }
    from(rootProject.file("LICENSE")) { into("META-INF") }
}
