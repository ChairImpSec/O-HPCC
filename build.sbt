val all_compilers = List("2.12.21", "2.13.18")

ThisBuild / version := "1.0"
ThisBuild / scalaVersion := all_compilers.head
ThisBuild / crossScalaVersions := all_compilers
ThisBuild / organization := "de.tu-darmstadt.informatik.impsec"

val spinalVersion = "1.15.1"
val spinalCore = "com.github.spinalhdl" %% "spinalhdl-core" % spinalVersion
val spinalLib = "com.github.spinalhdl" %% "spinalhdl-lib" % spinalVersion
val spinalIdslPlugin = compilerPlugin("com.github.spinalhdl" %% "spinalhdl-idsl-plugin" % spinalVersion)
val spinalDeps = Seq(spinalCore, spinalLib, spinalIdslPlugin)

val circeVersion = "0.14.17"
val circeCore = "io.circe" %% "circe-core" % circeVersion
val circeGeneric = "io.circe" %% "circe-generic" % circeVersion
val circeGenericExtra = "io.circe" %% "circe-generic-extras" % "0.14.4"
val circeDeps = Seq(circeCore, circeGeneric, circeGenericExtra)

lazy val hpcc = (project in file("."))
  .settings(
    name := "hpcc",
    Compile / scalaSource := baseDirectory.value / "hw" / "spinal",
    Compile / resourceDirectory := baseDirectory.value / "hw" / "resources",
    libraryDependencies ++= spinalDeps ++ circeDeps
  )

fork := true
