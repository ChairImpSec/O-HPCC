package ciphers.skinny

import ciphers.Sbox
import gadgets.masked_mul._
import spinal.core._

import scala.language.postfixOps

case class SKINNY64Sbox(numShares: Int, index: Int) extends Sbox(numShares) {
  // S-boxes 12-15: every output bit i is looped back to input bit i.
  private val innerSbox =
    if (Seq(12, 13, 14, 15).contains(index)) SKINNY64SboxLooped(numShares) else SKINNY64SboxDefault(numShares)
  override def totalRand = innerSbox.totalRand
  innerSbox.io.a := io.a
  innerSbox.io.random := io.random
  io.b := innerSbox.io.b
}

case class SKINNY64SboxDefault(numShares: Int) extends Sbox(numShares) {
  private val notion = SecurityNotion.Pini
  private val and2FirstSpec = new MaskedMul2Spec(numShares, notion = notion, numZ = 2)
  private val and2SecondSpec = new MaskedMul2Spec(numShares, notion = notion, numZ = 1)
  private val and3Spec = new MaskedMul3Spec(numShares, notion = notion, numZ = 2, hasYPort = true)

  override def totalRand = and2FirstSpec.numRandom.value + and2SecondSpec.numRandom.value + and3Spec.numRandom.value

  private val and2First = MaskedMul2(and2FirstSpec)
  private val and2Second = MaskedMul2(and2SecondSpec)
  private val and3 = MaskedMul3(and3Spec)

  and2First.io.random := io.random(0, and2FirstSpec.numRandom)
  and2Second.io.random := io.random(and2FirstSpec.numRandom.value, and2SecondSpec.numRandom)
  and3.io.random := io.random((and2FirstSpec.numRandom + and2SecondSpec.numRandom).value, and3Spec.numRandom)

  private val pipeline = RegNext(io.a)
  for ((share, shareIdx) <- io.a.zipWithIndex) {
    val x = (0 to 3) map (share(_).asBits(1 bit))
    val xreg = (0 to 3) map (pipeline(shareIdx)(_).asBits(1 bit))
    val cnst = if (shareIdx == 0) Bits(1 bit).getAllTrue else Bits(1 bit).getZero

    and2First.io.a(0)(shareIdx) := x(3) ^ cnst
    and2First.io.a(1)(shareIdx) := x(1)
    and2First.io.b(shareIdx) := x(0) ^ x(2)

    and2Second.io.a(0)(shareIdx) := x(2) ^ cnst
    and2Second.io.b(shareIdx) := x(3) ^ cnst

    and3.io.a(0)(shareIdx) := x(0)
    and3.io.a(1)(shareIdx) := x(3)
    and3.io.b(shareIdx) := x(2) ^ cnst
    and3.io.c(shareIdx) := x(1) ^ cnst

    val y0 = xreg(1) ^ and2First.io.z(0)(shareIdx) ^ and3.io.z(0)(shareIdx) ^ and3.io.z(1)(shareIdx)
    val y1 = xreg(0) ^ and2First.io.z(1)(shareIdx) ^ and3.io.z(1)(shareIdx)
    val y2 = xreg(3) ^ and3.io.y(shareIdx)
    val y3 = xreg(0) ^ and2Second.io.z(0)(shareIdx)

    io.b(shareIdx) := y3 ## y2 ## y1 ## y0
  }
}

case class SKINNY64SboxLooped(numShares: Int) extends Sbox(numShares) {
  private val and2FirstSpec = new MaskedMul2Spec(numShares, notion = SecurityNotion.OPini, numZ = 2)
  private val and2SecondSpec = new MaskedMul2Spec(numShares, notion = SecurityNotion.Pini, numZ = 1)
  private val and3Spec = new MaskedMul3Spec(numShares, notion = SecurityNotion.OPini, numZ = 2, hasYPort = true)

  override def totalRand = and2FirstSpec.numRandom.value + and2SecondSpec.numRandom.value + and3Spec.numRandom.value

  private val and2First = MaskedMul2(and2FirstSpec)
  private val and2Second = MaskedMul2(and2SecondSpec)
  private val and3 = MaskedMul3(and3Spec)

  and2First.io.random := io.random(0, and2FirstSpec.numRandom)
  and2Second.io.random := io.random(and2FirstSpec.numRandom.value, and2SecondSpec.numRandom)
  and3.io.random := io.random((and2FirstSpec.numRandom + and2SecondSpec.numRandom).value, and3Spec.numRandom)

  private val pipeline = RegNext(io.a)
  for ((share, shareIdx) <- io.a.zipWithIndex) {
    val x = (0 to 3) map (share(_).asBits(1 bit))
    val xreg = (0 to 3) map (pipeline(shareIdx)(_).asBits(1 bit))
    val cnst = if (shareIdx == 0) Bits(1 bit).getAllTrue else Bits(1 bit).getZero

    and2First.io.a(0)(shareIdx) := x(0) ^ x(2) ^ x(3)
    and2First.io.a(1)(shareIdx) := x(2)
    and2First.io.b(shareIdx) := x(1) ^ x(3)

    and2Second.io.a(0)(shareIdx) := x(0) ^ x(2)
    and2Second.io.b(shareIdx) := x(3)

    and3.io.a(0)(shareIdx) := x(0) ^ x(3) ^ cnst
    and3.io.a(1)(shareIdx) := x(3)
    and3.io.b(shareIdx) := x(2)
    and3.io.c(shareIdx) := x(1) ^ cnst

    val y0 = xreg(1) ^ and3.io.z(0)(shareIdx) ^ and2First.io.z(0)(shareIdx)
    val y1 = xreg(0) ^ and3.io.z(1)(shareIdx) ^ and2First.io.z(0)(shareIdx) ^ and2Second.io.z(0)(shareIdx)
    val y2 = xreg(1) ^ xreg(3) ^ and3.io.y(shareIdx) ^ cnst
    val y3 = xreg(0) ^ xreg(3) ^ and3.io.y(shareIdx) ^ and2First.io.z(1)(shareIdx) ^ cnst

    io.b(shareIdx) := y3 ## y2 ## y1 ## y0
  }
}
