package gadgets.masked_mul

import spinal.core._
import spinal.core.sim._

/** Software reference for the normal-basis field multipliers in [[GaloisField]].
  *
  * Kept separate from the hardware implementation so simulations can compare the generated RTL against an
  * independently evaluated version of the same arithmetic.
  */
object GaloisFieldReference {
  private def bit(value: BigInt, index: Int): Boolean = ((value >> index) & 1) == 1
  private def bool(value: Boolean): BigInt = if (value) 1 else 0

  def mul(width: Int, a: BigInt, b: BigInt): BigInt = width match {
    case 1 => a & b
    case 2 =>
      val a0 = bit(a, 0)
      val a1 = bit(a, 1)
      val b0 = bit(b, 0)
      val b1 = bit(b, 1)

      val front0 = a0 ^ a1
      val front1 = b0 ^ b1
      val middle0 = !(a0 && b0)
      val middle1 = !(a1 && b1)
      val middle2 = !(front0 && front1)

      bool(middle0 ^ middle2) | (bool(middle1 ^ middle2) << 1)
    case 4 =>
      val a0 = bit(a, 0)
      val a1 = bit(a, 1)
      val a2 = bit(a, 2)
      val a3 = bit(a, 3)
      val b0 = bit(b, 0)
      val b1 = bit(b, 1)
      val b2 = bit(b, 2)
      val b3 = bit(b, 3)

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

      val middle0 = !(b0 && a0)
      val middle1 = !(front6 && front7)
      val middle2 = !(b1 && a1)
      val middle3 = !(b2 && a2)
      val middle4 = !(front8 && front9)
      val middle5 = !(b3 && a3)
      val middle6 = !(front2 && front0)
      val middle7 = !(front4 && front5)
      val middle8 = !(front3 && front1)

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

      bool(back2) | (bool(back7) << 1) | (bool(back6) << 2) | (bool(back9) << 3)
    case other =>
      throw new IllegalArgumentException(s"no Galois field reference multiplier for bitWidth=$other")
  }
}

/** Purely combinational wrapper used to check the field multiplier itself. */
case class GaloisFieldMultiplier(width: Int) extends Component {
  val io = new Bundle {
    val a = in(Bits(width bits))
    val b = in(Bits(width bits))
    val z = out(Bits(width bits))
  }
  io.z := GaloisField.mulForWidth(width)(io.a, io.b)
}

object GaloisFieldSim extends App {
  for (width <- Seq(1, 2, 4)) {
    val elementCount = 1 << width
    SpinalInfo(s"Exhaustive field checks for GF(2^$width)")

    SimConfig.withVerilator.compile(GaloisFieldMultiplier(width)).doSim { dut =>
      val products = Array.ofDim[Int](elementCount, elementCount)
      for (a <- 0 until elementCount; b <- 0 until elementCount) {
        dut.io.a #= a
        dut.io.b #= b
        sleep(1)
        products(a)(b) = dut.io.z.toInt
      }

      for (a <- 0 until elementCount; b <- 0 until elementCount) {
        assert(
          products(a)(b) == GaloisFieldReference.mul(width, a, b).toInt,
          f"GF(2^$width): $a * $b = ${products(a)(b)}, reference says ${GaloisFieldReference.mul(width, a, b)}"
        )
        assert(products(a)(b) == products(b)(a), f"GF(2^$width): multiplication is not commutative for $a, $b")
      }

      val identity = elementCount - 1
      for (a <- 0 until elementCount) {
        assert(products(a)(identity) == a, f"GF(2^$width): $identity is not the multiplicative identity")
      }

      for (a <- 0 until elementCount; b <- 0 until elementCount; c <- 0 until elementCount) {
        assert(
          products(products(a)(b))(c) == products(a)(products(b)(c)),
          f"GF(2^$width): multiplication is not associative for $a, $b, $c"
        )
        assert(
          products(a)(b ^ c) == (products(a)(b) ^ products(a)(c)),
          f"GF(2^$width): multiplication does not distribute over addition for $a, $b, $c"
        )
      }

      for (a <- 1 until elementCount; b <- 1 until elementCount) {
        assert(products(a)(b) != 0, f"GF(2^$width): zero divisor found for $a, $b")
      }
    }
  }
}
