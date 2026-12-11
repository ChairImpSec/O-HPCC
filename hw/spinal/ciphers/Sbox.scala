package ciphers

import spinal.core._

import scala.language.postfixOps

abstract class Sbox(numShares: Int) extends Component {
  def totalRand: Int
  lazy val io = new Bundle {
    val a = in Vec (Bits(4 bits), numShares)
    val b = out Vec (Bits(4 bits), numShares)
    val random = in(Bits(totalRand bits))
  }
}
