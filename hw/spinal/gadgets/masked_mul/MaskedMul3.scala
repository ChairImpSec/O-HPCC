package gadgets.masked_mul

import gadgets.hpcc._
import spinal.core._

import scala.language.postfixOps

class MaskedMul3Spec(
    numShares: Int,
    bitWidth: BitCount = 1 bits,
    mul: (Bits, Bits) => Bits = (x, y) => x & y,
    notion: SecurityNotion.T = SecurityNotion.Pini,
    numZ: Int = 1,
    hasYPort: Boolean = false
) extends HPCCSpec(numShares, numZ, hasYPort, bitWidth, mul, notion) {}

case class MaskedMul3Io(spec: MaskedMul3Spec) extends Bundle {
  val a = in(Vec(spec.sharedF, spec.numZ))
  val b = in(spec.sharedF)
  val c = in(spec.sharedF)
  val random = in(Bits(spec.numRandom))
  val z = out(Vec(spec.sharedF, spec.numZ))
  val y = out(spec.hasYPort generate spec.sharedF)
}

case class MaskedMul3(spec: MaskedMul3Spec) extends Component {
  val io = MaskedMul3Io(spec)
  val hpcc = HPCC(spec)
  hpcc.io.a := io.a
  hpcc.io.b := io.b
  hpcc.io.c := io.c
  hpcc.io.random := io.random
  spec.hasYPort generate {
    io.y := hpcc.io.y
  }
  io.z := hpcc.io.z
}
