package ciphers.midori

import ciphers.Sbox
import gadgets.masked_mul._
import spinal.core._

import scala.language.postfixOps

case class Midori64Sbox(numShares: Int, index: Int, insecurelyUseOnlyPini: Boolean = false)
    extends Sbox(numShares) {
  def hasOwnOutputAsInput(idx: Int): Boolean = {
    val state: Seq[Set[Int]] = (0 until 64).map(i => Set(i))
    val permutation = Seq(7, 13, 2, 8, 9, 3, 12, 6, 14, 4, 11, 1, 0, 10, 5, 15)
    val shiftedState = new Array[Set[Int]](64)
    for (targetNibble <- 0 until 16) {
      val sourceNibble = permutation(targetNibble)
      for (bit <- 0 until 4) {
        shiftedState(targetNibble * 4 + bit) = state(sourceNibble * 4 + bit)
      }
    }
    val mixedState = Array.fill(64)(Set.empty[Int])
    for (block <- 0 until 4) {
      val blockOffset = block * 16
      for (targetNibble <- 0 until 4) {
        val targetOffset = blockOffset + (targetNibble * 4)
        for (sourceNibble <- 0 until 4 if sourceNibble != targetNibble) {
          val sourceOffset = blockOffset + (sourceNibble * 4)
          for (bit <- 0 until 4) {
            mixedState(targetOffset + bit) ++= shiftedState(sourceOffset + bit)
          }
        }
      }
    }

    val sboxRange = (idx * 4 until idx * 4 + 4).toSet
    sboxRange.exists { absoluteBitIdx =>
      mixedState(absoluteBitIdx).intersect(sboxRange).nonEmpty
    }
  }

  private val notion =
    if (!insecurelyUseOnlyPini && hasOwnOutputAsInput(index)) SecurityNotion.OPini else SecurityNotion.Pini
  private val and2FirstSpec =
    new MaskedMul2Spec(numShares, notion = notion, numZ = 2)
  private val and2SecondSpec = new MaskedMul2Spec(numShares, notion = notion, numZ = 2)
  private val and3Spec = new MaskedMul3Spec(numShares, notion = notion, numZ = 2, hasYPort = false)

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

    and2First.io.a(0)(shareIdx) := x(1) ^ x(3)
    and2First.io.a(1)(shareIdx) := x(2)
    and2First.io.b(shareIdx) := x(0)

    and2Second.io.a(0)(shareIdx) := x(0) ^ x(2)
    and2Second.io.a(1)(shareIdx) := x(1) ^ x(2)
    and2Second.io.b(shareIdx) := x(0) ^ x(3)

    and3.io.a(0)(shareIdx) := x(3)
    and3.io.a(1)(shareIdx) := x(0) ^ x(3)
    and3.io.b(shareIdx) := x(1)
    and3.io.c(shareIdx) := x(0) ^ x(2)

    val y0 = xreg(1) ^ and2First.io.z(0)(shareIdx) ^ and2First.io.z(1)(shareIdx) ^ and3.io.z(1)(shareIdx)
    val y1 = xreg(2) ^ and2Second.io.z(0)(shareIdx)
    val y2 = xreg(0) ^ xreg(3) ^ and2First.io.z(0)(shareIdx) ^ and3.io.z(1)(shareIdx) ^ cnst
    val y3 = and2First.io.z(1)(shareIdx) ^ and2Second.io.z(1)(shareIdx) ^ and3.io.z(0)(shareIdx) ^ cnst

    io.b(shareIdx) := y3 ## y2 ## y1 ## y0
  }
}
