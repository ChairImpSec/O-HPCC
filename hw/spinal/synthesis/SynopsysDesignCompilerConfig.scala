package synthesis

import spinal.core._

import java.nio.charset.StandardCharsets
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.{
  FileSystems,
  FileVisitResult,
  Files,
  Path,
  Paths,
  SimpleFileVisitor,
  StandardCopyOption,
  StandardOpenOption
}
import scala.sys.process._

object SynopsysDesignCompilerConfig {
  val proleadDontUseCells: Set[String] = Set(
    "FA*",
    "HA*",
    "AOI*",
    "OAI*",
    "CLKBUF*",
    "BUF*",
    "OR3*",
    "OR4*",
    "NOR3*",
    "NOR4*",
    "AND3*",
    "AND4*",
    "NAND3*",
    "NAND4*"
  )
}

/** Synthesize a SpinalHDL component with Synopsys Design Compiler. */
case class SynopsysDesignCompilerConfig(
    targetDirectory: String,
    compileOpt: Boolean = true,
    dontUseCells: Set[String] = Set.empty
) {
  def synthesizeVerilog[T <: Component](gen: SpinalReport[T]): Unit = {
    if (gen.globalData.config.mode != Verilog) {
      throw new RuntimeException("gen is not a Verilog report. This is currently not supported")
    }

    val verilogSources = gen.generatedSourcesPaths.filter(_.toLowerCase.endsWith(".v"))
    if (verilogSources.size != 1) {
      throw new RuntimeException("gen contains more than one RTL source file. This is currently not supported")
    }

    Files.createDirectories(Paths.get(targetDirectory))

    val top = gen.toplevelName
    val basename = Paths.get(verilogSources.head).getFileName.toString.stripSuffix(".v")
    val clockDomain = gen.toplevel.clockDomain.get
    val clockName = clockDomain.clock.getName()
    val clockPeriod =
      if (clockDomain.frequency != UnknownFrequency()) {
        (clockDomain.frequency.getValue.toTime.toBigDecimal / 1.0e-9).toLong.toString
      } else {
        SpinalWarning("Synthesis without clock frequency on clock domain. Defaulting to 10 MHz.")
        "100" // ns
      }

    val synVars = Map(
      "NETLIST_FILE_NAME" -> "netlist.v",
      "RTL_FILE_NAME" -> "rtl.v",
      "TOP_MODULE" -> top,
      "FLATTEN_BEFORE" -> "0",
      "COMPILE_OPT" -> (if (compileOpt) "1" else "0"),
      "PRESERVE_MODULE_PORTS" -> "0",
      "FLATTEN_AFTER" -> "0",
      "CLOCK_NAME" -> clockName,
      "CLOCK_PERIOD" -> clockPeriod,
      "DONT_USE_CELLS" -> dontUseCells.mkString(",")
    )

    runDcSynthesis(Paths.get(verilogSources.head), top, basename, synVars)
  }

  private def runDcSynthesis(
      rtl: Path,
      topModuleName: String,
      outputBasename: String,
      synVars: Map[String, String]
  ): Unit = {
    val netlistFileName = synVars("NETLIST_FILE_NAME")
    val synthScriptDir = getResourceFolder("/synthesis/dc_syn_scripts")
    val logFile = Paths.get(targetDirectory, s"$outputBasename.dc.log")

    var error: Throwable = null
    try {
      Files.copy(
        rtl,
        synthScriptDir.resolve(synVars("RTL_FILE_NAME")),
        StandardCopyOption.REPLACE_EXISTING
      )

      val logHeader =
          "============================================================\n" +
          s"Top: $topModuleName\n" +
          s"Settings: " + synVars.map { case (k, v) => s"\n\t$k=$v" }.mkString(", ") +
          "\n============================================================\n\n"
      Files.write(
        logFile,
        logHeader.getBytes(StandardCharsets.UTF_8),
        StandardOpenOption.CREATE,
        StandardOpenOption.TRUNCATE_EXISTING
      )

      SpinalProgress("Synthesize netlist")
      val synExit = Process(
        Seq("dc_shell", "-64bit", "-f", "synth.tcl"),
        synthScriptDir.toFile,
        synVars.toSeq: _*
      ).!(new ProcessLogger {
        override def out(s: => String): Unit = {
          SpinalInfo(s"$topModuleName > $s")
          Files.write(
            logFile,
            (s"$s\n").getBytes(StandardCharsets.UTF_8),
            StandardOpenOption.CREATE,
            StandardOpenOption.APPEND
          )
        }

        override def err(s: => String): Unit = {
          SpinalWarning(s"$topModuleName >$s")
          Files.write(
            logFile,
            (s"$s\n").getBytes(StandardCharsets.UTF_8),
            StandardOpenOption.CREATE,
            StandardOpenOption.APPEND
          )
        }

        override def buffer[T](f: => T): T = f
      })

      if (synExit != 0) {
        throw new RuntimeException(s"Failed to synthesize $topModuleName ($synExit)")
      }

      appendMetrics(logFile)

      SpinalProgress(s"Copy verilog to $targetDirectory/$outputBasename")
      Files.copy(
        synthScriptDir.resolve(netlistFileName),
        Paths.get(targetDirectory, s"$outputBasename.v"),
        StandardCopyOption.REPLACE_EXISTING
      )
    } catch {
      case t: Throwable => error = t
    } finally {
      deleteRecursively(synthScriptDir)
    }

    if (error != null) {
      throw error
    }
  }

  private def appendMetrics(logFile: Path): Unit = {
    val log = Files.readString(logFile, StandardCharsets.UTF_8)
    val nandAreaRegex = """1 GE = ([\d.]+)""".r
    val cellAreaRegex = """Total cell area:\s*([\d.]+)""".r
    val clockPeriodRegex = """CLOCK_PERIOD=([\d.]+)""".r
    val slackRegex = """(?i)slack\s*\((?:MET|VIOLATED)\)\s*([-+]?[\d.]+)""".r

    val nandArea = nandAreaRegex.findFirstMatchIn(log).map(_.group(1).toDouble)
    val cellArea = cellAreaRegex.findFirstMatchIn(log).map(_.group(1).toDouble)
    val clockPeriod = clockPeriodRegex.findFirstMatchIn(log).map(_.group(1).toDouble)
    val worstSlack =
      slackRegex.findAllMatchIn(log).map(_.group(1).toDouble).toList.reduceOption(_ min _)

    val result = new StringBuilder("\n---------- Metrics ----------\n")

    (nandArea, cellArea) match {
      case (Some(nand), Some(cell)) if nand > 0 =>
        result.append(s"NAND area: $nand\n")
        result.append(s"Total area: ${cell / nand} GE\n")
      case _ =>
        SpinalWarning("Failed to extract total area from DC log file")
    }

    (clockPeriod, worstSlack) match {
      case (Some(period), Some(slack)) =>
        val minPeriod = period - slack
        if (minPeriod > 0) {
          result.append(f"Worst slack: $slack%.4f ns\n")
          result.append(f"Min period: $minPeriod%.4f ns\n")
          result.append(f"Max frequency: ${1000.0 / minPeriod}%.3f MHz\n")
        } else {
          SpinalWarning("Failed to derive a positive minimum clock period from the DC log file")
        }
      case _ =>
        SpinalWarning("Failed to extract timing information from DC log file")
    }

    result.append("-------------------------------\n\n")
    Files.write(
      logFile,
      result.toString.getBytes(StandardCharsets.UTF_8),
      StandardOpenOption.CREATE,
      StandardOpenOption.APPEND
    )
  }

  private def getResourceFolder(resourcePath: String): Path = {
    val localTempDir = Files.createTempDirectory("synopsys_dc_syn_scripts")
    val uri = getClass.getResource(resourcePath).toURI
    if (uri.getScheme == "jar") {
      val fs = FileSystems.newFileSystem(uri, java.util.Collections.emptyMap[String, AnyRef]())
      try {
        val pathInJar = fs.getPath(resourcePath)
        copyFolder(pathInJar, localTempDir)
      } finally {
        fs.close()
      }
    } else {
      copyFolder(Paths.get(uri), localTempDir)
    }
    // Hidden files are not included in the resources in the .jar file, so we store them
    // with a DOT_ prefix and rename them after extraction.
    Files.walkFileTree(
      localTempDir,
      new SimpleFileVisitor[Path] {
        override def visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult = {
          renameIfDot(file)
          FileVisitResult.CONTINUE
        }

        override def postVisitDirectory(dir: Path, exc: java.io.IOException): FileVisitResult = {
          if (dir != localTempDir) {
            renameIfDot(dir)
          }
          FileVisitResult.CONTINUE
        }

        private def renameIfDot(path: Path): Unit = {
          val fileName = path.getFileName.toString
          if (fileName.startsWith("DOT_")) {
            val newName = "." + fileName.stripPrefix("DOT_")
            Files.move(path, path.resolveSibling(newName), StandardCopyOption.REPLACE_EXISTING)
          }
        }
      }
    )
    localTempDir
  }

  private def copyFolder(source: Path, target: Path): Unit = {
    Files.walkFileTree(
      source,
      new SimpleFileVisitor[Path] {
        override def preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult = {
          val relPath = source.relativize(dir).toString
          Files.createDirectories(target.resolve(relPath))
          FileVisitResult.CONTINUE
        }

        override def visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult = {
          val relPath = source.relativize(file).toString
          Files.copy(file, target.resolve(relPath), StandardCopyOption.REPLACE_EXISTING)
          FileVisitResult.CONTINUE
        }
      }
    )
  }

  private def deleteRecursively(path: Path): Unit = {
    if (Files.exists(path)) {
      Files.walkFileTree(
        path,
        new SimpleFileVisitor[Path] {
          override def visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult = {
            Files.delete(file)
            FileVisitResult.CONTINUE
          }

          override def postVisitDirectory(dir: Path, exc: java.io.IOException): FileVisitResult = {
            Files.delete(dir)
            FileVisitResult.CONTINUE
          }
        }
      )
    }
  }
}
