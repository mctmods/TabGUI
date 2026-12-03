import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
	id("net.fabricmc.fabric-loom")
	`maven-publish`
	id("org.jetbrains.kotlin.jvm") version "2.5.0"
	id("org.jetbrains.kotlin.plugin.compose") version "2.5.0"
}

repositories {
	maven("https://repo.polyfrost.org/releases")
	// Transitive dependencies of OneConfig
	google()
	maven("https://api.modrinth.com/maven") { content { includeGroup("maven.modrinth") } }
	maven("https://maven.terraformersmc.com/releases") { content { includeGroup("com.terraformersmc") } }
}

loom {
	splitEnvironmentSourceSets()
	accessWidenerPath = file("src/main/resources/tabgui.classtweaker")

	mods {
		register("tabgui") {
			sourceSet(sourceSets.main.get())
			sourceSet(sourceSets.getByName("client"))
		}
	}
}

fabricApi {
	configureTests {
		createSourceSet = true
		modId = "tabgui-gametest"
		enableGameTests = false
		enableClientGameTests = true
		eula = true
	}
}

// Loom wires this into every run task; only clear the gametest folder for a gametest run,
// so runClient works while a gametest window is still open
val runningClientGameTest = gradle.startParameter.taskNames.any { it.contains("ClientGameTest") }
for (name in listOf("deleteGameTestRunDir", "acceptGameTestEula")) {
	tasks.named(name) {
		val enabled = runningClientGameTest // a local copy keeps the build script out of the configuration cache
		onlyIf { enabled }
	}
}

dependencies {
	// To change the versions see the gradle.properties file
	minecraft("com.mojang:minecraft:${providers.gradleProperty("minecraft_version").get()}")
	implementation("net.fabricmc:fabric-loader:${providers.gradleProperty("loader_version").get()}")

	// Fabric API. This is technically optional, but you probably want it anyway.
	implementation("net.fabricmc.fabric-api:fabric-api:${providers.gradleProperty("fabric_api_version").get()}")
	implementation("net.fabricmc:fabric-language-kotlin:${providers.gradleProperty("fabric_kotlin_version").get()}")
	implementation("org.polyfrost.oneconfig:${providers.gradleProperty("minecraft_version").get()}-fabric:${providers.gradleProperty("oneconfig_version").get()}")

	testImplementation(kotlin("test"))
}

tasks.test {
	useJUnitPlatform()
}

tasks.processResources {
	val version = version
	inputs.property("version", version)

	filesMatching("fabric.mod.json") {
		expand("version" to version)
	}
}

tasks.withType<JavaCompile>().configureEach {
	options.release = 25
}

kotlin {
	compilerOptions {
		jvmTarget = JvmTarget.JVM_25
	}
}

java {
	// Loom will automatically attach sourcesJar to a RemapSourcesJar task and to the "build" task
	// if it is present.
	// If you remove this line, sources will not be generated.
	withSourcesJar()

	sourceCompatibility = JavaVersion.VERSION_25
	targetCompatibility = JavaVersion.VERSION_25
}

tasks.jar {
	val projectName = project.name
	inputs.property("projectName", projectName)

	from("LICENSE") {
		rename { "${it}_$projectName" }
	}
}

// configure the maven publication
publishing {
	publications {
		register<MavenPublication>("mavenJava") {
			from(components["java"])
		}
	}

	// See https://docs.gradle.org/current/userguide/publishing_maven.html for information on how to set up publishing.
	repositories {
		// Add repositories to publish to here.
		// Notice: This block does NOT have the same function as the block in the top level.
		// The repositories here will be used for publishing your artifact, not for
		// retrieving dependencies.
	}
}
