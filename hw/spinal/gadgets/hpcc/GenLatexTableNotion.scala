package gadgets.hpcc

import gadgets.masked_mul.SecurityNotion

/** Generates the PINI and O-PINI HPCC cost tables (m cubic outputs x optional y byproduct).
  *
  * Run without arguments to generate both tables, or pass `Pini` / `OPini` to generate only one.
  */
object GenLatexTableNotion {
  private case class NotionSpec(notion: SecurityNotion.T, output: String, caption: String, label: String)

  private val specs = Seq(
    NotionSpec(
      notion = SecurityNotion.Pini,
      output = "hw/gen/hpcc_pini_stats.tex",
      caption = "Hardware cost of \\HPCC in $\\F_2$ synthesized against the NanGate 45\\,nm cell library.",
      label = "tab:hpcc-eval"
    ),
    NotionSpec(
      notion = SecurityNotion.OPini,
      output = "hw/gen/hpcc_opini_stats.tex",
      caption = "Hardware cost of \\OHPCC in $\\F_2$ synthesized against the NanGate 45\\,nm cell library.",
      label = "tab:ohpcc-eval"
    )
  )

  def main(args: Array[String]): Unit = {
    val selected = args.headOption match {
      case None => specs
      case Some(name) =>
        val matches = specs.filter(_.notion.toString.equalsIgnoreCase(name))
        if (matches.isEmpty) {
          sys.error(s"unknown security notion '$name'; expected Pini or OPini")
        }
        matches
    }
    selected.foreach(generate)
  }

  private def generate(spec: NotionSpec): Unit = {
    val orders = List(1, 2, 3)

    EvalTable.withWriter(spec.output) { log =>
      log("\\begin{table}[ht]")
      log("    \\centering")
      log("    \\setlength{\\tabcolsep}{4pt}")

      for ((d, idx) <- orders.zipWithIndex) {
        genSubfloat(spec.notion, d).foreach(log)
        if (idx < orders.length - 1) {
          log("    \\hfill")
        }
      }

      log(s"    \\caption{${spec.caption}}")
      log(s"    \\label{${spec.label}}")
      log("\\end{table}")
    }
  }

  private def genSubfloat(notion: SecurityNotion.T, d: Int): List[String] = {
    val shares = d + 1
    val ms = List(1, 2, 4)
    val ys = List(false, true)

    case class Row(m: Int, y: Boolean, rand: String, area: String)

    val rows = ms.flatMap { m =>
      ys.map { y =>
        val baseName = s"HPCC_${notion}_1bits_${shares}shares_${m}z" + (if (y) "_y" else "")
        val stats = EvalTable.parseGadget(
          s"hw/gen/hpcc/rtl/$baseName.v",
          s"hw/gen/hpcc/gate/$baseName.dc.log"
        )
        Row(m, y, EvalTable.optional(stats.randomBits), EvalTable.optional(stats.area))
      }
    }

    val header = Seq("$m$", "$y$", "\\textbf{Rand.} [bit]", "\\textbf{Area} [GE]")
    val bodyCells = rows.map { r =>
      Seq(s"\\multirow{2}{*}{${r.m}}", if (r.y) "1" else "0", r.rand, r.area)
    }

    val widths = header.indices.map { i =>
      (header(i).length +: bodyCells.map(_(i).length)).max
    }

    val lines = scala.collection.mutable.ListBuffer[String]()
    lines += s"    \\subfloat[$$d = $d$$]{%"
    lines += "        \\begin{tabular}{llcc}"
    lines += "            \\toprule"
    lines += "            " + EvalTable.renderRow(header, widths)
    lines += "            \\midrule"

    for ((m, mIdx) <- ms.zipWithIndex) {
      for ((y, yIdx) <- ys.zipWithIndex) {
        val row = rows(mIdx * ys.length + yIdx)
        val cols =
          if (yIdx == 0) Seq(s"\\multirow{2}{*}{$m}", "0", row.rand, row.area)
          else Seq("", "1", row.rand, row.area)
        lines += "            " + EvalTable.renderRow(cols, widths)
      }
      if (mIdx < ms.length - 1) {
        lines += "            \\midrule"
      }
    }

    lines += "            \\bottomrule"
    lines += "        \\end{tabular}%"
    lines += "    }"

    lines.toList
  }
}
