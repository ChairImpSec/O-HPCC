package gadgets.masked_mul

import spinal.core._

import scala.language.postfixOps

object GaloisField {
  def mulGF4(a: Bits, b: Bits): Bits = {
    require(a.getWidth == 2 && b.getWidth == 2, "mulGF4 operates on 2-bit GF(2^2) elements")
    val a0 = a(0)
    val a1 = a(1)
    val b0 = b(0)
    val b1 = b(1)

    val front0 = a0 ^ a1
    val front1 = b0 ^ b1

    val middle0 = ~(a0 & b0)
    val middle1 = ~(a1 & b1)
    val middle2 = ~(front0 & front1)

    val result = Bits(2 bits)
    result(0) := middle0 ^ middle2
    result(1) := middle1 ^ middle2
    result
  }

  def mulGF16(a: Bits, b: Bits): Bits = {
    require(a.getWidth == 4 && b.getWidth == 4, "mulGF16 operates on 4-bit GF(2^4) elements")
    val a0 = a(0)
    val a1 = a(1)
    val a2 = a(2)
    val a3 = a(3)
    val b0 = b(0)
    val b1 = b(1)
    val b2 = b(2)
    val b3 = b(3)

    val front0 = a2 ^ a0
    val front1 = a3 ^ a1
    val front2 = b2 ^ b0
    val front3 = b3 ^ b1
    val front4 = front1 ^ front0
    val front5 = front3 ^ front2
    val front6 = a1 ^ a0
    val front7 = b1 ^ b0
    val front8 = a3 ^ a2
    val front9 = b3 ^ b2

    val middle0 = ~(b0 & a0)
    val middle1 = ~(front6 & front7)
    val middle2 = ~(b1 & a1)
    val middle3 = ~(b2 & a2)
    val middle4 = ~(front8 & front9)
    val middle5 = ~(b3 & a3)
    val middle6 = ~(front2 & front0)
    val middle7 = ~(front4 & front5)
    val middle8 = ~(front3 & front1)

    val back0 = middle6 ^ middle8
    val back1 = middle0 ^ middle1
    val back2 = back0 ^ back1
    val back3 = middle6 ^ middle7
    val back4 = middle1 ^ middle2
    val back5 = middle3 ^ back0
    val back6 = middle4 ^ back5
    val back7 = back3 ^ back4
    val back8 = middle5 ^ back3
    val back9 = middle4 ^ back8

    val result = Bits(4 bits)
    result(0) := back2
    result(1) := back7
    result(2) := back6
    result(3) := back9
    result
  }

  def mulForWidth(width: Int): (Bits, Bits) => Bits = width match {
    case 1 => (x: Bits, y: Bits) => x & y
    case 2 => mulGF4
    case 4 => mulGF16
    case w => throw new IllegalArgumentException(s"no Galois field multiplier implemented for bitWidth=$w")
  }
}
