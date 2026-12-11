package ciphers.prince

import ciphers.Sbox
import gadgets.masked_mul._
import spinal.core._

import scala.language.postfixOps

case class PRINCESbox(numShares: Int, index: Int) extends Sbox(numShares) {
  private val notion = if (Seq(15, 11, 7, 3).contains(index)) SecurityNotion.OPini else SecurityNotion.Pini
  private val and2Spec = new MaskedMul2Spec(numShares, notion = notion, numZ = 1)
  private val and3FirstSpec = new MaskedMul3Spec(numShares, notion = notion, numZ = 2, hasYPort = true)
  private val and3SecondSpec = new MaskedMul3Spec(numShares, notion = notion, numZ = 2, hasYPort = true)

  override def totalRand = and2Spec.numRandom.value + and3FirstSpec.numRandom.value + and3SecondSpec.numRandom.value

  private val and2 = MaskedMul2(and2Spec)
  private val and3First = MaskedMul3(and3FirstSpec)
  private val and3Second = MaskedMul3(and3SecondSpec)

  and2.io.random := io.random(0, and2Spec.numRandom)
  and3First.io.random := io.random(and2Spec.numRandom.value, and3FirstSpec.numRandom)
  and3Second.io.random := io.random((and2Spec.numRandom + and3FirstSpec.numRandom).value, and3SecondSpec.numRandom)

  private val pipeline = RegNext(io.a)
  for ((share, shareIdx) <- io.a.zipWithIndex) {
    val x = (0 to 3) map (share(_).asBits(1 bit))
    val xr = (0 to 3) map (pipeline(shareIdx)(_).asBits(1 bit))
    val cnst = if (shareIdx == 0) Bits(1 bit).getAllTrue else Bits(1 bit).getZero

    and2.io.a(0)(shareIdx) := x(0)
    and2.io.b(shareIdx) := x(1) ^ x(3)

    and3First.io.a(0)(shareIdx) := x(0)
    and3First.io.a(1)(shareIdx) := x(1)
    and3First.io.b(shareIdx) := x(2)
    and3First.io.c(shareIdx) := x(0) ^ x(3) ^ cnst

    and3Second.io.a(0)(shareIdx) := x(0) ^ x(2)
    and3Second.io.a(1)(shareIdx) := x(2)
    and3Second.io.b(shareIdx) := x(3)
    and3Second.io.c(shareIdx) := x(1) ^ x(2)

    val y0 = xr(2) ^ xr(3) ^ and2.io.z(0)(shareIdx) ^ and3Second.io.z(1)(shareIdx) ^ and3First.io.z(1)(shareIdx) ^ cnst
    val y1 = xr(2) ^ and3First.io.y(shareIdx) ^ and3Second.io.y(shareIdx) ^ and3First.io.z(1)(shareIdx) ^ cnst
    val y2 = xr(0) ^ xr(3) ^ and2.io.z(0)(shareIdx) ^ and3First.io.z(0)(shareIdx) ^
      and3Second.io.y(shareIdx) ^ and3Second.io.z(0)(shareIdx)
    val y3 = xr(1) ^ xr(3) ^ and3Second.io.z(0)(shareIdx) ^ and3First.io.z(1)(shareIdx) ^ cnst

    io.b(shareIdx) := y3 ## y2 ## y1 ## y0
  }
}
