package ciphers

import spinal.core._
import spinal.lib.{master, slave}

import scala.language.postfixOps

abstract class Cipher(numShares: Int, maskedKey: Boolean) extends Component {
  def totalRand: Int
  def keySize: BitCount
  def stateSize: BitCount
  def latency: CyclesCount
  lazy val io = new Bundle {
    val key = in Vec (Bits(keySize), if (maskedKey) numShares else 1)
    val input = slave Flow Vec(Bits(stateSize), numShares)
    val random = in Bits (totalRand bits)
    val output = master Flow Vec(Bits(stateSize), numShares)
  }
}
