package ciphers

import java.io.{File, PrintWriter}
import scala.io.Source
import scala.util.Try

object GenLatexTable {
  case class CipherMeta(name: String, prefix: String, dir: String, blockSizeBits: Int)
  case class OtherCipherMeta(
      name: String,
      order: Int,
      design: String,
      latency: String,
      rand: Int,
      areaStandalone: Int,
      citation: String,
      maxFreqMHz: Option[Double] = None
  )

  case class RowData(
      design: String,
      latency: String,
      maxFreqMHz: Option[Double],
      rand: Int,
      areaStandalone: Int,
      areaWithPrng: Int,
      ref: String,
      isNew: Boolean
  )

  def main(args: Array[String]): Unit = {
    val orders = List(1, 2, 3)
    val ciphers = List(
      CipherMeta("\\textsc{PRESENT}", "PRESENT_80bits_", "present", 64),
      CipherMeta("\\textsc{PRINCE}", "PRINCE_", "prince", 64),
      CipherMeta("\\textsc{Midori64}", "Midori64_", "midori", 64),
      CipherMeta("\\textsc{SKINNY64-64}", "SKINNY64_64bits_", "skinny", 64)
    )

    // Related works with public RTL (areas in um^2, max frequency in MHz) are synthesized with
    // the same DC flow and settings as our ciphers, in the internal related_work repository
    // (commit a2b66e8, results/summary.tsv); the comment after each value names the design there.
    val otherCiphers = List(
      // Not reproduced, just copied from the respective work

      // Low-Latency Hardware Masking of PRINCE
      OtherCipherMeta(
        "\\textsc{PRINCE}",
        1,
        "5-share TI \\tnote{e}",
        "12",
        0,
        42158,
        "DBLP:conf/cosade/MullerMM21"
      ),
      OtherCipherMeta(
        "\\textsc{PRINCE}",
        1,
        "4-share TI \\tnote{e}",
        "12",
        0,
        26158,
        "DBLP:conf/cosade/MullerMM21"
      ),
      
      // Low-Latency Low-Randomness First-Order OPINI Gadgets and Their Formal Verification
      OtherCipherMeta(
        "\\textsc{PRINCE}",
        1,
        "GOM \\tnote{a,f,g}",
        "14",
        320,
        13080,
        "DBLP:journals/tches/WuFLWW26",
        Some(1000 / 1.39) // reported critical path delay: 1.39 ns
      ),
      OtherCipherMeta(
        "\\textsc{PRESENT}",
        1,
        "GOM \\tnote{f}",
        "31",
        360,
        13900,
        "DBLP:journals/tches/WuFLWW26",
        Some(1000 / 1.55) // reported critical path delay: 1.55 ns
      ),

      // Resynthesised against NANG45 using compile -map_effort medium

      // Second-Order SCA Security with almost no Fresh Randomness
      OtherCipherMeta(
        "\\textsc{Midori64}",
        2,
        "NullFresh2",
        "64",
        128,
        math.round(14958.5096f / 0.798f),
        "DBLP:journals/tches/ShahmirzadiM21a",
        Some(735.294)
      ),
      OtherCipherMeta(
        "\\textsc{SKINNY64-64}",
        2,
        "NullFresh2",
        "128",
        128,
        math.round(10513.1177f / 0.798f),
        "DBLP:journals/tches/ShahmirzadiM21a",
        Some(1666.667)
      ),
      OtherCipherMeta(
        "\\textsc{PRINCE}",
        2,
        "NullFresh2",
        "84",
        128,
        math.round(19839.8754f / 0.798f),
        "DBLP:journals/tches/ShahmirzadiM21a",
        Some(729.927)
      ),
      OtherCipherMeta(
        "\\textsc{PRESENT}",
        2,
        "NullFresh2 \\tnote{d}",
        "666",
        128,
        math.round(4304.4119f / 0.798f),
        "DBLP:journals/tches/ShahmirzadiM21a",
        Some(1612.903)
      ),

      // Low-Latency and Low-Randomness Second-Order Masked Cubic Functions
      OtherCipherMeta(
        "\\textsc{Midori64}",
        2,
        "LL-Cubic",
        "34",
        34,
        math.round(36677.1430f / 0.798f),
        "DBLP:journals/tches/ShahmirzadiDM23",
        Some(862.069)
      ),
      OtherCipherMeta(
        "\\textsc{PRINCE}",
        2,
        "LL-Cubic",
        "24",
        41,
        math.round(56506.9106f / 0.798f),
        "DBLP:journals/tches/ShahmirzadiDM23",
        Some(684.932)
      ),
      OtherCipherMeta(
        "\\textsc{SKINNY64-64}",
        2,
        "LL-Cubic",
        "64",
        22,
        math.round(24771.7813f / 0.798f),
        "DBLP:journals/tches/ShahmirzadiDM23",
        Some(1492.537)
      ),

      // Re-Consolidating First-Order Masking Schemes Nullifying Fresh Randomness
      OtherCipherMeta(
        "\\textsc{Midori64}",
        1,
        "NullFresh \\tnote{b}",
        "32",
        0,
        math.round(7547.2178f / 0.798f),
        "DBLP:journals/tches/ShahmirzadiM21",
        Some(735.294)
      ),
      OtherCipherMeta(
        "\\textsc{PRESENT}",
        1,
        "NullFresh \\tnote{b,d}",
        "565",
        0,
        math.round(1847.1040f / 0.798f),
        "DBLP:journals/tches/ShahmirzadiM21",
        Some(1666.667)
      ),
      OtherCipherMeta(
        "\\textsc{PRINCE}",
        1,
        "NullFresh",
        "24",
        0,
        math.round(11398.6318f / 0.798f),
        "DBLP:journals/tches/ShahmirzadiM21",
        Some(854.701)
      ),

      // TSM+ and OTSM - Correct Application of Time Sharing Masking in Round-Based Designs
      OtherCipherMeta(
        "\\textsc{PRINCE}",
        1,
        "TSM$^+$-OTSM \\tnote{a,b,c,g}",
        "14",
        280,
        math.round(9466.1417f / 0.798f),
        "DBLP:journals/iacr/RahimiM26",
        Some(502.513)
      ),

      // Generic Hardware Private Circuits Towards Automated Generation of Composable Secure Gadgets
      OtherCipherMeta(
        "\\textsc{PRESENT}",
        1,
        "GHPC$_{LL}$-based",
        "31",
        1152,
        math.round(20876.7435f / 0.798f),
        "DBLP:journals/tches/KnichelSM22",
        Some(666.667)
      ),
      OtherCipherMeta(
        "\\textsc{PRESENT}",
        1,
        "GHPC-based",
        "62",
        72,
        math.round(24053.3153f / 0.798f),
        "DBLP:journals/tches/KnichelSM22",
        Some(704.225)
      )
    )

    val latexRows = scala.collection.mutable.ListBuffer[String]()

    val cycleRegex = """(?i)"number_of_clock_cycles"\s*:\s*(\d+)""".r
    val randomRegex = """io_random\[(\d+):0\]""".r
    val areaRegex = """Total area:\s*([\d\.]+)\s*GE""".r
    val maxFreqRegex =
      """(?i)max(?:imum)?\.?\s*(?:clock\s*)?freq(?:uency)?\s*(?:\(MHz\))?\s*[:=]\s*([\d\.]+)""".r

    latexRows += "    \\begin{tabular}{@{}clcccccc@{}} \\toprule"
    latexRows += "        \\textbf{$d$} & \\textbf{Design} & \\textbf{Latency} & \\textbf{Thrpt.} & \\textbf{Rand.} & \\multicolumn{2}{c}{\\textbf{Area} [GE]} & \\textbf{Ref.} \\\\"
    latexRows += "        \\cmidrule{6-7} & & [cycle] & [Mbps] & [bit/cycle] & core & w/ PRNG & \\\\ \\midrule"

    for ((meta, cIdx) <- ciphers.zipWithIndex) {
      latexRows += s"        & \\multicolumn{7}{l}{\\rule{0pt}{3ex}${meta.name}} \\\\ \\midrule"

      for ((d, oIdx) <- orders.zipWithIndex) {
        val shares = d + 1
        val baseName = s"${meta.prefix}${shares}shares"

        val configPath = s"prolead/config/$baseName.json"
        val logPath = s"hw/gen/${meta.dir}/gate/$baseName.dc.log"

        var latencyVal = "???"
        var randBitsOpt: Option[Int] = None
        var areaStandaloneOpt: Option[Int] = None
        var maxFreqMHzOpt: Option[Double] = None

        val configFile = new File(configPath)
        if (configFile.exists()) {
          try {
            val source = Source.fromFile(configFile)
            val content =
              try source.mkString
              finally source.close()

            cycleRegex.findFirstMatchIn(content).foreach { m =>
              latencyVal = (m.group(1).toInt - 1).toString
            }

            randomRegex.findFirstMatchIn(content).foreach { m =>
              randBitsOpt = Some(m.group(1).toInt + 1)
            }
          } catch {
            case _: Exception =>
          }
        }

        val logFile = new File(logPath)
        if (logFile.exists()) {
          try {
            val source = Source.fromFile(logFile)
            val content =
              try source.mkString
              finally source.close()

            areaRegex.findFirstMatchIn(content).foreach { m =>
              areaStandaloneOpt = Some(Math.round(m.group(1).toDouble).toInt)
            }

            maxFreqMHzOpt = maxFreqRegex.findFirstMatchIn(content).map(m => m.group(1).toDouble)
          } catch {
            case _: Exception =>
          }
        }

        val ourRand = randBitsOpt.getOrElse(0)
        val ourAreaStandalone = areaStandaloneOpt.getOrElse(0)
        val ourAreaWithPrng = (areaStandaloneOpt, randBitsOpt) match {
          case (Some(standalone), Some(randBits)) => Math.round(standalone + (randBits * 39.4)).toInt
          case _                                  => 0
        }

        val ourRow = RowData(
          design = "\\textbf{\\OHPCC{}-based}" + (if (meta.dir == "prince") " \\tnote{a}" else ""),
          latency = latencyVal,
          maxFreqMHz = maxFreqMHzOpt,
          rand = ourRand,
          areaStandalone = ourAreaStandalone,
          areaWithPrng = ourAreaWithPrng,
          ref = "\\textbf{[new]}",
          isNew = true
        )

        val matchingComparisons = otherCiphers.filter(other => other.name == meta.name && other.order == d)
        val otherRows = matchingComparisons.map { other =>
          val areaWithPrng = Math.round(other.areaStandalone + (other.rand * 39.4)).toInt
          RowData(
            design = other.design,
            latency = other.latency,
            maxFreqMHz = other.maxFreqMHz,
            rand = other.rand,
            areaStandalone = other.areaStandalone,
            areaWithPrng = areaWithPrng,
            ref = s"\\cite{${other.citation}}",
            isNew = false
          )
        }

        val allRows = ourRow :: otherRows
        val sortedRows = allRows.sortBy { row =>
          val latencyInt =
            try { row.latency.toInt }
            catch { case _: Exception => Int.MaxValue }
          (latencyInt, row.areaWithPrng)
        }

        val totalRows = sortedRows.size

        for ((row, rIdx) <- sortedRows.zipWithIndex) {
          val prefix =
            if (rIdx == 0) s"        \\multirow{$totalRows}{*}{$d} " else "                                    "

          val latStr = if (row.isNew) {
            if (row.latency != "???") s"\\textbf{${row.latency}}" else ""
          } else {
            row.latency
          }

          val throughputStr = (row.maxFreqMHz, Try(row.latency.toInt).toOption) match {
            case (Some(freq), Some(cycles)) if cycles > 0 =>
              val formatted = Math.round(meta.blockSizeBits * freq / cycles).toString
              if (row.isNew) s"\\textbf{$formatted}" else formatted
            case _ => "--"
          }

          val randStr = if (row.isNew) {
            randBitsOpt.map(b => s"\\textbf{$b}").getOrElse("")
          } else {
            s"${row.rand}"
          }

          val areaStr = if (row.isNew) {
            areaStandaloneOpt.map(a => s"\\textbf{$a}").getOrElse("")
          } else {
            s"${row.areaStandalone}"
          }

          val prngStr = if (row.isNew) {
            (areaStandaloneOpt, randBitsOpt) match {
              case (Some(_), Some(_)) => s"\\textbf{${row.areaWithPrng}}"
              case _                  => ""
            }
          } else {
            s"${row.areaWithPrng}"
          }

          latexRows += s"$prefix & ${row.design} & $latStr & $throughputStr & $randStr & $areaStr & $prngStr & ${row.ref} \\\\"
        }

        if (oIdx < orders.length - 1) {
          latexRows += "        \\cmidrule{2-8}"
        }
      }

      if (cIdx < ciphers.length - 1) {
        latexRows += "        \\midrule"
      }
    }

    latexRows += "        \\bottomrule"
    latexRows += "    \\end{tabular}"

    val writer = new PrintWriter(new File("hw/gen/ciphers_stats.tex"))
    def log(msg: String): Unit = {
      println(msg)
      writer.println(msg)
    }

    try {
      log("\\begin{table}[!p]")
      log("    \\centering")
      log("    \\setlength{\\tabcolsep}{4.5pt}")
      log("    \\caption{Implementation cost of masked round-based ciphers using different gadgets.}")
      log("    \\label{tab:eval:ciphers}")
      log("    \\begin{threeparttable}")
      log("")
      latexRows.foreach(log)
      log("")
      log("    \\begin{tablenotes}[flushleft]")
      log("    \\footnotesize")
      log("    \\item [a] Secure in the Robust-but-Relaxed model, except for the middle rounds.")
      log("    \\item [b] Synthesized design does not apply masking to the key.")
      log("    \\item [c] Synthesized design includes encryption and decryption.")
      log(
        "    \\item [d] Using a nibble-serial instead of round-based design, included as the only relevant reference design."
      )
      log("    \\item [e] Synthesized by reference work using the NanGate 15\\,nm cell library.")
      log("    \\item [f] Synthesized by reference work using the NanGate 45\\,nm cell library.")
      log(
        "    \\item [g] The authors report 12 cycles, but the reference implementation has 14 cycles of latency."
      )
      log("    \\end{tablenotes}")
      log("    \\end{threeparttable}")
      log("\\end{table}")
    } finally {
      writer.close()
    }
  }
}
