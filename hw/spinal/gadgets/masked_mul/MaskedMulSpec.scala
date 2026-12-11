package gadgets.masked_mul

import spinal.core._

import scala.language.postfixOps

abstract class MaskedMulSpec(
    val numShares: Int,
    val bitWidth: BitCount = 1 bits,
    val mul: (Bits, Bits) => Bits = (x, y) => x & y,
    val notion: SecurityNotion.T = SecurityNotion.Pini
) {
  require(bitWidth.value > 0, "bit_width must be at least one bit")
  require(numShares > 1, "must use at least two shares")

  def fileName: String
  def numRandom: BitCount

  def F: Bits = Bits(bitWidth)
  def sharedF: Vec[Bits] = Vec(F, numShares)
  def quad: Int = numShares * (numShares - 1) / 2
  def cube: Int = numShares * (numShares - 1) * (numShares - 2) / 2

  override def toString =
    s"MaskedMulSpec(numShares = $numShares, bitWidth = $bitWidth, notion = $notion, mul = ...)"

}
