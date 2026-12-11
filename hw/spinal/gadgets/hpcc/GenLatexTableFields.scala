package gadgets.hpcc

import gadgets.hpc3_2.HPC3_2Spec
import gadgets.masked_mul.SecurityNotion
import spinal.core._

import scala.collection.mutable.ListBuffer
import scala.language.postfixOps

/** Compares HPCC and HPC3.2 against externally reported 3-input multiplication gadgets across
  * F_2, F_{2^2}, and F_{2^4}.
  */
object GenLatexTableFields {
  case class StaticGadgetMeta(name: String, latency: Int, rand: Int, area: Option[Int], citation: String)

  sealed trait GadgetSlot
  case object HpccSlot extends GadgetSlot
  case object Hpc32x2Slot extends GadgetSlot
  case class StaticSlot(meta: StaticGadgetMeta) extends GadgetSlot

  case class FieldMeta(label: String, width: Int)

  // Randomness is derived directly from the gadgets' own numRandom formulas, not hardcoded.
  def hpccRand(width: Int, d: Int): Int =
    new HPCCSpec(
      numShares = d + 1,
      numZ = 1,
      hasYPort = false,
      bitWidth = width bits,
      notion = SecurityNotion.Pini
    ).numRandom.value

  // The 3-input gadget is built from two 2-input HPC3.2 instances, so randomness doubles.
  def hpc32x2Rand(width: Int, d: Int): Int =
    2 * new HPC3_2Spec(numShares = d + 1, bitWidth = width bits).numRandom.value

  def areaCells(areaOpt: Option[Int], rand: Int, bold: Boolean): (String, String) = {
    def wrap(s: String) = if (bold) s"\\textbf{$s}" else s
    val standalone = areaOpt.map(_.toString).getOrElse("-")
    val withPrng = EvalTable.areaWithPrng(areaOpt, rand).map(_.toString).getOrElse("-")
    (wrap(standalone), wrap(withPrng))
  }

  def renderSlot(slot: GadgetSlot, width: Int, d: Int): (String, String, String, String, String, String) =
    slot match {
      case HpccSlot =>
        val rand = hpccRand(width, d)
        val areaOpt = EvalTable.parseArea(s"hw/gen/hpcc/gate/HPCC_Pini_${width}bits_${d + 1}shares_1z.dc.log")
        val (standalone, withPrng) = areaCells(areaOpt, rand, bold = true)
        (
          "\\textbf{\\HPCC}",
          "\\textbf{1}",
          s"\\textbf{$rand}",
          standalone,
          withPrng,
          "\\textbf{[new]}"
        )
      case Hpc32x2Slot =>
        val rand = hpc32x2Rand(width, d)
        val areaOpt = EvalTable
          .parseArea(s"hw/gen/hpc3_2/gate/HPC3_2_${width}bits_${d + 1}shares.dc.log")
          .map(_ * 2)
        val (standalone, withPrng) = areaCells(areaOpt, rand, bold = false)
        ("$2\\times\\text{HPC3.2}$", "2", rand.toString, standalone, withPrng, "\\cite{DBLP:journals/tches/HadzicB25}")
      case StaticSlot(meta) =>
        val (standalone, withPrng) = areaCells(meta.area, meta.rand, bold = false)
        (meta.name, meta.latency.toString, meta.rand.toString, standalone, withPrng, s"\\cite{${meta.citation}}")
    }

  // Area figures synthesized by us using Yosys from the reference design; see \tnote{a}.
  def compress(rand: Int, area: Int): StaticGadgetMeta =
    StaticGadgetMeta("compress\\tnote{a}", 2, rand, Some(area), "DBLP:journals/tches/CassiersGMMN24")

  // Not derivable from our own gadgets: numbers taken verbatim from the cited works.
  val staticGadgets: Map[(String, Int), List[StaticGadgetMeta]] = Map(
    ("$\\F_2$", 1) -> List(
      StaticGadgetMeta("$\\text{GHPC}_\\text{LL}$", 1, 8, Some(141), "DBLP:journals/tches/KnichelSM22"),
      StaticGadgetMeta("TSM", 1, 10, Some(164), "DBLP:journals/tches/VDBGV24"),
      StaticGadgetMeta("GHPC", 2, 1, Some(183), "DBLP:journals/tches/KnichelSM22"),
      compress(rand = 3, area = 116)
    ),
    ("$\\F_2$", 2) -> List(
      StaticGadgetMeta("HO-TSM", 2, 30, Some(474), "DBLP:journals/tches/VDBGV25"),
      compress(rand = 9, area = 321)
    ),
    ("$\\F_2$", 3) -> List(compress(rand = 18, area = 643)),
    ("$\\F_{2^2}$", 1) -> List(compress(rand = 9, area = 381)),
    ("$\\F_{2^2}$", 2) -> List(compress(rand = 27, area = 1012)),
    ("$\\F_{2^2}$", 3) -> List(compress(rand = 54, area = 1994)),
    ("$\\F_{2^4}$", 1) -> List(compress(rand = 27, area = 1207)),
    ("$\\F_{2^4}$", 2) -> List(compress(rand = 81, area = 3132)),
    ("$\\F_{2^4}$", 3) -> List(compress(rand = 162, area = 6110))
  )

  def slotsFor(fieldLabel: String, d: Int): List[GadgetSlot] =
    HpccSlot :: staticGadgets.getOrElse((fieldLabel, d), Nil).map(StaticSlot) ::: List(Hpc32x2Slot)

  sealed trait Emit
  case class DataRow(cols: Array[String]) extends Emit
  case class RuleLine(text: String) extends Emit

  def main(args: Array[String]): Unit = {
    val fields = List(FieldMeta("$\\F_2$", 1), FieldMeta("$\\F_{2^2}$", 2), FieldMeta("$\\F_{2^4}$", 4))
    val orders = List(1, 2, 3)

    val emits = new ListBuffer[Emit]()

    for ((field, fIdx) <- fields.zipWithIndex) {
      val slotsByOrder = orders.map(d => d -> slotsFor(field.label, d))
      val totalFieldRows = slotsByOrder.map(_._2.size).sum

      var firstRowOfField = true
      for (((d, slots), oIdx) <- slotsByOrder.zipWithIndex) {
        var firstRowOfOrder = true
        for (slot <- slots) {
          val (name, latency, rand, standalone, wprng, ref) = renderSlot(slot, field.width, d)
          val fieldCell = if (firstRowOfField) s"\\multirow{$totalFieldRows}{*}{${field.label}}" else ""
          val dCell = if (firstRowOfOrder) s"\\multirow{${slots.size}}{*}{$d}" else ""
          emits += DataRow(Array(fieldCell, dCell, name, latency, rand, standalone, wprng, ref))
          firstRowOfField = false
          firstRowOfOrder = false
        }
        if (oIdx < slotsByOrder.length - 1) emits += RuleLine("\\cmidrule{2-8}")
      }
      if (fIdx < fields.length - 1) emits += RuleLine("\\midrule")
    }
    emits += RuleLine("\\bottomrule")

    val widths = (0 until 8).map { i =>
      emits.collect { case DataRow(cols) => cols(i).length }.max
    }

    EvalTable.withWriter("hw/gen/hpcc_compare_stats.tex") { log =>
      log("\\begin{table}[ht]")
      log("    \\centering")
      log("    \\small")
      log("    \\begin{threeparttable}")
      log("    \\begin{tabular}{lllccccc}")
      log("        \\toprule")
      log(
        "        \\textbf{Field} & \\textbf{$d$} & \\textbf{Gadget} & \\textbf{Latency} & \\textbf{Rand.} & \\multicolumn{2}{c}{\\textbf{Area} [GE]} & \\textbf{Reference} \\\\"
      )
      log("        \\cmidrule(lr){6-7}")
      log("         &  &  & [cycles] & [bits] & Standalone & w/ PRNG &  \\\\")
      log("        \\midrule")

      emits.foreach {
        case DataRow(cols) =>
          log("        " + cols.zip(widths).map { case (c, w) => EvalTable.padRight(c, w) }.mkString(" & ") + " \\\\")
        case RuleLine(text) =>
          log("        " + text)
      }

      log("    \\end{tabular}")
      log("    \\begin{tablenotes}[flushleft]")
      log("    \\footnotesize")
      log("    \\item [a] Synthesized using Yosys~\\cite{software/yosys}.")
      log("    \\end{tablenotes}")
      log("    \\end{threeparttable}")
      log(
        "    \\caption{Comparison of masked 3-input multiplication gadgets across finite fields $\\F_2, \\F_{2^2}, \\F_{2^4}$ and security orders $d \\in \\{1, 2, 3\\}$.}"
      )
      log("    \\label{tab:hpcc-compare}")
      log("\\end{table}")
    }
  }
}
