package gadgets.hpcc

import scala.collection.mutable.ListBuffer

/** Generates the O-PINI gadget comparison table for various security orders. */
object GenLatexTable {
  case class OtherGadgetMeta(
      name: String,
      order: Int,
      latency: String,
      rand: Int,
      area: Int,
      citation: String
  )

  case class RowData(
      name: String,
      latency: String,
      rand: String,
      areaStandalone: String,
      areaWithPrng: String,
      ref: String,
      isNew: Boolean
  )

  def main(args: Array[String]): Unit = {
    val orders = List(1, 2, 3)

    val ohpccParsed = orders.map { d =>
      val shares = d + 1
      val baseName = s"HPCC_OPini_1bits_${shares}shares_1z"
      d -> EvalTable.parseGadget(s"hw/gen/hpcc/rtl/$baseName.v", s"hw/gen/hpcc/gate/$baseName.dc.log")
    }.toMap

    val hpccParsed = orders.map { d =>
      val shares = d + 1
      val baseName = s"HPCC_Pini_1bits_${shares}shares_1z"
      d -> EvalTable.parseGadget(s"hw/gen/hpcc/rtl/$baseName.v", s"hw/gen/hpcc/gate/$baseName.dc.log")
    }.toMap

    val hpc4Parsed = orders.map { d =>
      val shares = d + 1
      val baseName = s"HPC4_1bits_${shares}shares"
      d -> EvalTable.parseGadget(s"hw/gen/hpc4/rtl/$baseName.v", s"hw/gen/hpc4/gate/$baseName.dc.log")
    }.toMap

    val otherGadgets = List[OtherGadgetMeta](
      OtherGadgetMeta("OTSM", 1, "1", 14, math.round(136.7240f / 0.798f), "DBLP:journals/iacr/RahimiM26"),
      OtherGadgetMeta("GOM", 1, "1", 8, math.round(140.98f / 0.798f), "DBLP:journals/tches/WuFLWW26")
    )

    val latexRows = new ListBuffer[String]()

    latexRows += "    \\begin{tabular}{clccccc} \\toprule"
    latexRows += "        \\textbf{$d$} & \\textbf{Gadget} & \\textbf{Latency} & \\textbf{Rand.} & \\multicolumn{2}{c}{\\textbf{Area} [GE]} & \\textbf{Ref.} \\\\"
    latexRows += "        \\cmidrule{5-6} & & [cycle] & [bit] & core & w/ PRNG & \\\\ \\midrule"

    for ((d, oIdx) <- orders.zipWithIndex) {

      val ohpcc = ohpccParsed(d)
      val ourRow = RowData(
        name = "\\textbf{\\OHPCC{}}",
        latency = "1",
        rand = EvalTable.optional(ohpcc.randomBits),
        areaStandalone = EvalTable.optional(ohpcc.area),
        areaWithPrng = EvalTable.optional(EvalTable.areaWithPrng(ohpcc.area, ohpcc.randomBits)),
        ref = "\\textbf{[new]}",
        isNew = true
      )

      val hpcc = hpccParsed(d)
      val hpccRandReshared = hpcc.randomBits.map(_ + d)
      val hpccRow = RowData(
        name = "HPCC w. refresh",
        latency = "2",
        rand = EvalTable.optional(hpccRandReshared),
        areaStandalone = EvalTable.optional(hpcc.area),
        areaWithPrng = EvalTable.optional(EvalTable.areaWithPrng(hpcc.area, hpccRandReshared)),
        ref = "\\cite{DBLP:journals/tches/ReiterM26}",
        isNew = false
      )

      val hpc4AreaRaw = hpc4Parsed(d).area
      val quad = (d + 1) * d / 2

      val hpc4x2Rand = Some(2 * quad * 5)
      val hpc4x2Area = hpc4AreaRaw.map(_ * 2)
      val hpc4x2Row = RowData(
        name = "2$\\times$ HPC4",
        latency = "2",
        rand = EvalTable.optional(hpc4x2Rand),
        areaStandalone = EvalTable.optional(hpc4x2Area),
        areaWithPrng = EvalTable.optional(EvalTable.areaWithPrng(hpc4x2Area, hpc4x2Rand)),
        ref = "\\cite{DBLP:journals/tches/CassiersSV24}",
        isNew = false
      )

      val matchingComparisons = otherGadgets.filter(_.order == d)
      val staticRows = matchingComparisons.map { other =>
        RowData(
          name = other.name,
          latency = other.latency,
          rand = other.rand.toString,
          areaStandalone = other.area.toString,
          areaWithPrng = EvalTable.areaWithPrng(Some(other.area), other.rand).get.toString,
          ref = s"\\cite{${other.citation}}",
          isNew = false
        )
      }

      val allRows = ourRow :: hpccRow :: hpc4x2Row :: staticRows.toList
      val sortedRows = allRows.sortBy { row =>
        val latInt =
          try { row.latency.toInt }
          catch { case _: Exception => Int.MaxValue }
        val prngInt =
          try { row.areaWithPrng.toInt }
          catch { case _: Exception => Int.MaxValue }
        (latInt, prngInt)
      }

      val totalRows = sortedRows.size

      for ((row, rIdx) <- sortedRows.zipWithIndex) {
        val dNotation = s"\\textbf{$d}"
        val prefix =
          if (rIdx == 0) s"        \\multirow{$totalRows}{*}{$dNotation} "
          else "                                            "

        val latStr = if (row.isNew) s"\\textbf{${row.latency}}" else row.latency
        val randStr = if (row.isNew && row.rand != "???") s"\\textbf{${row.rand}}" else row.rand
        val areaStr =
          if (row.isNew && row.areaStandalone != "???") s"\\textbf{${row.areaStandalone}}" else row.areaStandalone
        val prngStr = if (row.isNew && row.areaWithPrng != "???") s"\\textbf{${row.areaWithPrng}}" else row.areaWithPrng

        latexRows += s"$prefix & ${row.name} & $latStr & $randStr & $areaStr & $prngStr & ${row.ref} \\\\"
      }

      if (oIdx < orders.length - 1) {
        latexRows += "        \\cmidrule{2-7}"
      }
    }

    latexRows += "    \\bottomrule"
    latexRows += "    \\end{tabular}"

    EvalTable.withWriter("hw/gen/gadgets_stats.tex") { log =>
      log("\\begin{table}[t]")
      log("    \\centering")
      log(
        "    \\caption{Cost of O-PINI 3-input AND gadgets at various security orders $d$.}"
      )
      log("    \\label{tab:eval:gadgets}")
      log("")
      latexRows.foreach(log)
      log("")
      log("\\end{table}")
    }
  }
}
