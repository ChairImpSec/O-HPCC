package prolead

import io.circe._
import io.circe.generic.extras.Configuration
import io.circe.generic.extras.auto._
import io.circe.syntax.EncoderOps
import org.apache.commons.io.{FileUtils, FilenameUtils}
import spinal.core.{Component, SpinalInfo, SpinalReport}

import java.io.File
import java.nio.file.{Files, Paths, StandardOpenOption}

abstract class ProleadConfigWriter[T <: Component](
    targetDirectory: String,
    numberOfSimulations: Long = 100000000L,
    numberOfSimulationsPerStep: Long = 1000000L,
    numberOfSimulationsPerWrite: Long = 10000000L
) {
  implicit val snakeCaseConfig: Configuration = Configuration.default.withSnakeCaseMemberNames

  def generateProleadConfig(gen: SpinalReport[T], performanceConfig: PerformanceConfig): ProleadConfig

  def writeProleadConfig(
      gen: SpinalReport[T],
      gateSourceDirectory: String,
      performanceConfig: PerformanceConfig
  ): Unit = {
    val verilog_source = gen.generatedSourcesPaths.filter(_.toLowerCase.endsWith(".v"))
    if (verilog_source.size != 1) {
      throw new RuntimeException(s"gen contains more than one RTL source file. This is currently not supported")
    }
    val cfg = generateProleadConfig(gen, performanceConfig)

    val rtl = verilog_source.head
    val basename = FilenameUtils.getBaseName(rtl)
    SpinalInfo(s"Generate PROLEAD configuration to $targetDirectory")

    val configDirectory = new File(targetDirectory, "config")
    val gateDirectory = new File(targetDirectory, "gate")

    FileUtils.forceMkdir(configDirectory)
    FileUtils.forceMkdir(gateDirectory)
    FileUtils.copyFile(
      Paths.get(gateSourceDirectory, FilenameUtils.getName(rtl)).toFile,
      Paths.get(gateDirectory.getPath, FilenameUtils.getName(rtl)).toFile
    )
    val _ = Files.writeString(
      Paths.get(configDirectory.getPath, s"$basename.json"),
      cfg.asJson.printWith(Printer.spaces2.copy(dropNullValues = true)),
      StandardOpenOption.CREATE,
      StandardOpenOption.TRUNCATE_EXISTING
    )
  }
}
