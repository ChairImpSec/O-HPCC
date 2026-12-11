package gadgets.hpcc

import java.io.{File, PrintWriter}
import scala.io.Source

/** Shared helpers for the LaTeX evaluation-table generators. */
object EvalTable {
  /** Area cost of one bit of fresh randomness in GE, used for the "with PRNG" columns. */
  val AreaPerRandomBit = 39.4

  case class GadgetStats(randomBits: Option[Int], area: Option[Int])

  private def readText(path: String): Option[String] = {
    val file = new File(path)
    if (!file.exists()) None
    else {
      try {
        val source = Source.fromFile(file)
        try Some(source.mkString) finally source.close()
      } catch {
        case _: Exception => None
      }
    }
  }

  def parseGadget(rtlPath: String, logPath: String): GadgetStats = {
    val randRegex = """input\s+wire\s+(?:\[\s*(\d+)\s*:\s*0\s*\])?\s*io_random""".r

    val randomBits = readText(rtlPath).flatMap { content =>
      val topModuleRegex = """(?s)module\s+[a-zA-Z0-9_]+\s*\((.*?)\);""".r
      topModuleRegex.findFirstMatchIn(content).flatMap { moduleMatch =>
        val portListText = moduleMatch.group(1)
        randRegex.findFirstMatchIn(portListText) match {
          case Some(m) =>
            val highBit = m.group(1)
            Some(if (highBit != null) highBit.toInt + 1 else 1)
          case None =>
            if (portListText.contains("io_random")) Some(1) else None
        }
      }
    }

    GadgetStats(randomBits, parseArea(logPath))
  }

  def parseArea(logPath: String): Option[Int] = {
    val areaRegex = """Total area:\s*([\d\.]+)\s*GE""".r
    readText(logPath).flatMap { content =>
      areaRegex.findFirstMatchIn(content).map(m => Math.round(m.group(1).toDouble).toInt)
    }
  }

  def areaWithPrng(area: Option[Int], randomBits: Int): Option[Int] =
    area.map(a => Math.round(a + randomBits * AreaPerRandomBit).toInt)

  def areaWithPrng(area: Option[Int], randomBits: Option[Int]): Option[Int] =
    for {
      a <- area
      r <- randomBits
    } yield Math.round(a + r * AreaPerRandomBit).toInt

  def optional(value: Option[Int]): String = value.map(_.toString).getOrElse("???")

  def padRight(s: String, width: Int): String = s + " " * math.max(0, width - s.length)

  def renderRow(cols: Seq[String], widths: Seq[Int]): String =
    cols.zip(widths).map { case (c, w) => padRight(c, w) }.mkString(" & ") + " \\\\"

  def withWriter(path: String)(body: (String => Unit) => Unit): Unit = {
    val writer = new PrintWriter(new File(path))
    def log(line: String): Unit = {
      println(line)
      writer.println(line)
    }
    try body(log) finally writer.close()
  }
}
