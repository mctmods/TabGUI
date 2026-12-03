import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
	id("net.fabricmc.fabric-loom")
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

// A failed gametest exits with a test report instead of opening Fabric's error window, which has to be closed by hand
loom.runs.matching { it.name == "clientGameTest" }.configureEach { property("fabric.noGui", "true") }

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
	minecraft("com.mojang:minecraft:${providers.gradleProperty("minecraft_version").get()}")
	implementation("net.fabricmc:fabric-loader:${providers.gradleProperty("loader_version").get()}")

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
