package gadgets.hpc3_2

import gadgets.masked_mul._
import spinal.core._
import spinal.lib._

import scala.language.postfixOps

class HPC3_2Spec(
    numShares: Int,
    bitWidth: BitCount = 1 bits,
    mul: (Bits, Bits) => Bits = (x, y) => x & y
) extends MaskedMulSpec(numShares, bitWidth, mul, SecurityNotion.Pini) {
  def numRandom: BitCount = (bitWidth.value * quad * 2) bits
  def fileName: String = f"HPC3_2_${bitWidth.value}bits_${numShares}shares"
}

case class HPC3_2Io(g: HPC3_2Spec) extends Bundle {
  val a = in(g.sharedF)
  val b = in(g.sharedF)
  val randomR = in(Bits(g.numRandom / (2 bits)))
  val randomP = in(Bits(g.numRandom / (2 bits)))
  val z = out(g.sharedF)
}

case class HPC3_2(g: HPC3_2Spec) extends Component {
  val io = HPC3_2Io(g)

  val r = Vec(Vec(g.F, g.numShares), g.numShares)
  val p = Vec(Vec(g.F, g.numShares), g.numShares)

  var idx = 0
  for (i <- 0 until g.numShares) {
    for (j <- i + 1 until g.numShares) {
      val nextR = io.randomR(idx, g.bitWidth)
      r(i)(j) := nextR
      r(j)(i) := nextR

      val nextP = io.randomP(idx, g.bitWidth)
      p(i)(j) := nextP
      p(j)(i) := nextP

      idx += g.bitWidth.value
    }
  }

  for (i <- 0 until g.numShares) {
    val v = (0 until g.numShares).filterNot(_ == i).map(j => RegNext(r(i)(j) ^ io.b(j))).reduceBalancedTree(_ ^ _)
    val w = (0 until g.numShares)
      .filterNot(_ == i)
      .map(j => {
        if (j == (i + 1) % g.numShares) {
          RegNext(p(i)(j) ^ g.mul(io.a(i), r(i)(j) ^ io.b(i)))
        } else {
          RegNext(p(i)(j) ^ g.mul(io.a(i), r(i)(j)))
        }
      })
      .reduceBalancedTree(_ ^ _)
    io.z(i) := g.mul(RegNext(io.a(i)), v) ^ w
  }
}

object HPC3_2Syn extends App {
  val genOnly = args.contains("gen-only")

  for (width <- Seq(1, 2, 4)) {
    val mul = GaloisField.mulForWidth(width)
    for (numShares <- 2 to 4) {
      val cfg = new HPC3_2Spec(numShares = numShares, bitWidth = width bits, mul = mul)
      val gen = Config.spinal.copy(netlistFileName = f"${cfg.fileName}.v").generateVerilog(HPC3_2(cfg))
      if (!genOnly) {
        Config.dc.synthesizeVerilog(gen)
      }
    }
  }
}
