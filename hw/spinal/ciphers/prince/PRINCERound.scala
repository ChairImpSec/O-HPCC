package ciphers.prince

import spinal.core._

import scala.language.postfixOps

case class Round(numShares: Int, maskedKey: Boolean) extends Component {
  private val sboxes = Seq.tabulate(16)(PRINCESbox(numShares, _))
  val totalRand = sboxes map (s => s.totalRand) sum

  val io = new Bundle {
    val state = in Vec (Bits(64 bits), numShares)
    val k1 = in Vec (Bits(64 bits), if (maskedKey) numShares else 1)
    val rc = in Bits (64 bits)
    val forward = in Bool ()
    val backward = in Bool ()
    val random = in Bits (totalRand bits)
    val next = out Vec (Bits(64 bits), numShares)
    val finalState = out Vec (Bits(64 bits), numShares)
  }

  private var randIdx = 0
  for (i <- 0 until 16) {
    sboxes(i).io.random := io.random(randIdx, sboxes(i).totalRand bits)
    randIdx += sboxes(i).totalRand
  }

  private val transformBefore = Vec(io.state.zipWithIndex.map { case (s, i) =>
    Cat(s.subdivideIn(4 bits).map(c => PRINCE.transformForSboxInverse(c, i)))
  })

  private val shiftRowsForward = Vec(io.state.map(PRINCE.shiftRows(_)))
  private val keyAddForward =
    if (maskedKey) shiftRowsForward ^ io.k1 else Vec(shiftRowsForward.updated(0, shiftRowsForward(0) ^ io.k1(0)))
  private val rcAddForward = Vec(keyAddForward.updated(0, keyAddForward(0) ^ io.rc))

  private val sboxInp = Vec(Bits(64 bits), numShares)
  private val sboxOut = Vec(Bits(64 bits), numShares)
  for (i <- 0 until 16) {
    (sboxInp, sboxes(i).io.a).zipped.foreach((share, sinp) => sinp := share(i * 4 + 3 downto i * 4))
    (sboxOut, sboxes(i).io.b).zipped.foreach((share, sout) => share(i * 4 + 3 downto i * 4) := sout)
  }

  private val transformAfter = Vec(sboxOut.zipWithIndex.map { case (s, i) =>
    Cat(s.subdivideIn(4 bits).map(c => PRINCE.transformForSboxInverse(c, i)))
  })

  private val mPrimeInp = Vec(Bits(64 bits), numShares)
  private val mPrimeOut = Vec(Bits(64 bits), numShares)

  private val mPrimes = Seq.fill(numShares)(MPrime())
  (mPrimeInp, mPrimes).zipped.foreach((share, mprime) => mprime.io.state := share)
  (mPrimeOut, mPrimes).zipped.foreach((share, mprime) => share := mprime.io.next)

  private val keyAddBackward =
    if (maskedKey) transformAfter ^ io.k1 else Vec(transformAfter.updated(0, transformAfter(0) ^ io.k1(0)))
  private val rcAddBackward = Vec(keyAddBackward.updated(0, keyAddBackward(0) ^ io.rc))
  private val shiftRowsBackward = Vec(rcAddBackward.map(PRINCE.shiftRows(_, inverse = true)))

  sboxInp := Mux(io.forward, rcAddForward, transformBefore)
  mPrimeInp := Mux(io.backward, shiftRowsBackward, sboxOut)
  io.next := mPrimeOut
  io.finalState := Vec(rcAddBackward)
}
