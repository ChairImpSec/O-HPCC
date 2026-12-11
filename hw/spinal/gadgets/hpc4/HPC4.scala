package gadgets.hpc4

import gadgets.masked_mul._
import spinal.core._
import spinal.lib._

import scala.language.postfixOps

class HPC4Spec(
    numShares: Int,
    bitWidth: BitCount = 1 bits,
    mul: (Bits, Bits) => Bits = (x, y) => x & y
) extends MaskedMulSpec(numShares, bitWidth, mul, SecurityNotion.OPini) {
  def numRandom: BitCount = (bitWidth.value * quad * 5) bits
  def fileName: String = f"HPC4_${bitWidth.value}bits_${numShares}shares"
}

case class HPC4Io(g: HPC4Spec) extends Bundle {
  val a = in(g.sharedF)
  val b = in(g.sharedF)
  val randomR = in(Bits((g.numRandom.value / 5 * 3) bits))
  val randomP = in(Bits((g.numRandom.value / 5 * 2) bits))
  val z = out(g.sharedF)
}

case class HPC4(g: HPC4Spec) extends Component {
  val io = HPC4Io(g)

  val r = Vec(Vec(g.F, g.numShares), g.numShares)
  val rPrime = Vec(Vec(g.F, g.numShares), g.numShares)
  val p = Vec(Vec(g.F, g.numShares), g.numShares)
  val pPrime = Vec(Vec(g.F, g.numShares), g.numShares)

  var rIdx = 0
  var pIdx = 0
  for (i <- 0 until g.numShares) {
    for (j <- i + 1 until g.numShares) {
      val nextR = io.randomR(rIdx, g.bitWidth)
      r(i)(j) := nextR
      r(j)(i) := nextR
      rIdx += g.bitWidth.value

      val nextP = io.randomP(pIdx, g.bitWidth)
      p(i)(j) := nextP
      p(j)(i) := nextP
      pIdx += g.bitWidth.value

      val nextPPrime = io.randomP(pIdx, g.bitWidth)
      pPrime(i)(j) := nextPPrime
      pPrime(j)(i) := nextPPrime
      pIdx += g.bitWidth.value
    }
    for (
      j <- 0 until g.numShares
      if j != i
    ) {
      rPrime(i)(j) := io.randomR(rIdx, g.bitWidth)
      rIdx += g.bitWidth.value
    }
  }

  for (i <- 0 until g.numShares) {
    val v = (0 until g.numShares)
      .filterNot(_ == i)
      .map(j => RegNext(rPrime(i)(j) ^ r(i)(j) ^ io.b(j)))
      .reduceBalancedTree(_ ^ _)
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
    val wPrime = (0 until g.numShares)
      .filterNot(_ == i)
      .map(j => RegNext(pPrime(i)(j) ^ g.mul(io.a(i), rPrime(i)(j))))
      .reduceBalancedTree(_ ^ _)
    io.z(i) := g.mul(RegNext(io.a(i)), v) ^ w ^ wPrime
  }
}

object HPC4Syn extends App {
  val genOnly = args.contains("gen-only")

  for (numShares <- 2 to 4) {
    val cfg = new HPC4Spec(numShares = numShares)
    val gen = Config.spinal.copy(netlistFileName = f"${cfg.fileName}.v").generateVerilog(HPC4(cfg))
    if (!genOnly) {
      Config.dc.synthesizeVerilog(gen)
    }
  }
}
