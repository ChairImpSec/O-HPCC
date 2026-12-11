package gadgets.masked_mul

import gadgets.hpc3_2._
import gadgets.hpc4._
import spinal.core._

import scala.language.postfixOps

class MaskedMul2Spec(
    numShares: Int,
    bitWidth: BitCount = 1 bits,
    mul: (Bits, Bits) => Bits = (x, y) => x & y,
    notion: SecurityNotion.T = SecurityNotion.Pini,
    val numZ: Int = 1
) extends MaskedMulSpec(numShares, bitWidth, mul, notion) {
  override def fileName: String = s"MaskedMul2_${notion}_${bitWidth.value}bits_${numShares}shares_${numZ}z"

  override def numRandom: BitCount =
    if (notion == SecurityNotion.OPini) {
      (bitWidth.value * (numZ * 2 + 3) * quad) bits
    } else {
      (bitWidth.value * (numZ + 1) * quad) bits
    }
}

case class MaskedMul2Io(spec: MaskedMul2Spec) extends Bundle {
  val a = in(Vec(spec.sharedF, spec.numZ))
  val b = in(spec.sharedF)
  val random = in(Bits(spec.numRandom))
  val z = out(Vec(spec.sharedF, spec.numZ))
}

case class MaskedMul2(spec: MaskedMul2Spec) extends Component {
  val io = MaskedMul2Io(spec)
  spec.notion match {
    case SecurityNotion.Pini =>
      val hpc3_2g = new HPC3_2Spec(numShares = spec.numShares, bitWidth = spec.bitWidth, mul = spec.mul)
      val r = io.random(0 until spec.quad)
      for (i <- 0 until spec.numZ) {
        val p = io.random(spec.quad * (i + 1), spec.quad bits)
        val hpc3_2 = HPC3_2(hpc3_2g)
        hpc3_2.io.a := io.a(i)
        hpc3_2.io.b := io.b
        hpc3_2.io.randomR := r
        hpc3_2.io.randomP := p
        io.z(i) := hpc3_2.io.z
      }

    case SecurityNotion.OPini =>
      val hpc4g = new HPC4Spec(numShares = spec.numShares, bitWidth = spec.bitWidth, mul = spec.mul)
      val r = io.random(0 until spec.quad * 3)
      for (i <- 0 until spec.numZ) {
        val p = io.random(spec.quad * (3 + 2 * i), (spec.quad * 2) bits)
        val hpc4 = HPC4(hpc4g)
        hpc4.io.a := io.a(i)
        hpc4.io.b := io.b
        hpc4.io.randomR := r
        hpc4.io.randomP := p
        io.z(i) := hpc4.io.z
      }
  }
}
