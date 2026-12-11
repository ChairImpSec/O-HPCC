package ciphers.midori

import ciphers.{Cipher, CipherSim, CipherTestVector}
import spinal.core._
import spinal.lib._

import scala.language.postfixOps

case class Midori64(numShares: Int, maskedKey: Boolean = true, insecurelyUseOnlyPini: Boolean = false)
    extends Cipher(numShares, maskedKey) {
  private val sboxes = Seq.tabulate(16)(Midori64Sbox(numShares, _, insecurelyUseOnlyPini))

  override def totalRand: Int = sboxes.map(_.totalRand).sum
  override def keySize: BitCount = 128 bits
  override def stateSize: BitCount = 64 bits
  override def latency: CyclesCount = 16 cycles

  private def roundConstant(round: UInt) = round.mux(
    0 -> B"0001010110110011",
    1 -> B"0111100011000000",
    2 -> B"1010010000110101",
    3 -> B"0110001000010011",
    4 -> B"0001000001001111",
    5 -> B"1101000101110000",
    6 -> B"0000001001100110",
    7 -> B"0000101111001100",
    8 -> B"1001010010000001",
    9 -> B"0100000010111000",
    10 -> B"0111000110010111",
    11 -> B"0010001010001110",
    12 -> B"0101000100110000",
    13 -> B"1111100011001010",
    14 -> B"1101111110010000",
    15 -> B"0000000000000000"
  )

  private def mixColumn(state: Bits) = {
    val chunks = state.subdivideIn(4 bits)
    // Every output nibble is the XOR of all input nibbles except itself
    Cat(chunks.map(chunk => chunks.filterNot(_ == chunk).reduceBalancedTree(_ ^ _)))
  }

  private def shiftRows(state: Bits) = {
    val permutation = Seq(
      7, 13, 2, 8, 9, 3, 12, 6, 14, 4, 11, 1, 0, 10, 5, 15
    )
    val chunks = state.subdivideIn(4 bits)
    Cat(permutation.map(chunks))
  }

  private var randIdx = 0
  for (i <- 0 until 16) {
    sboxes(i).io.random := io.random(randIdx, sboxes(i).totalRand bits)
    randIdx += sboxes(i).totalRand
  }

  private val lastRound = Bool()
  val round = Counter(0 to 15, !lastRound)
  round.value.removeInitAssignments()
  lastRound := round.willOverflowIfInc

  private val validReg = Bool()
  when(io.input.valid) {
    round.clear()
    validReg := False
  } otherwise {
    validReg := lastRound
  }
  io.output.valid := validReg & RegNext(!validReg)

  private val k0 = Vec(io.key.map(_(127 downto 64)))
  private val k1 = Vec(io.key.map(_(63 downto 0)))
  private val wk = k0 ^ k1

  private val p0 =
    if (maskedKey) io.input.payload ^ wk else Vec(io.input.payload.updated(0, io.input.payload(0) ^ wk(0)))
  private val rc = roundConstant(round)

  private val sboxInp = Vec(Bits(64 bits), numShares)
  private val sboxOut = Vec(Bits(64 bits), numShares)

  for (i <- 0 until 16) {
    (sboxInp, sboxes(i).io.a).zipped.foreach((share, sinp) => sinp := share(i * 4 + 3 downto i * 4))
    (sboxOut, sboxes(i).io.b).zipped.foreach((share, sout) => share(i * 4 + 3 downto i * 4) := sout)
  }

  private val shifted = sboxOut.map(shiftRows)
  private val mixed = Vec(shifted.map(s => Cat(s.subdivideIn(16 bits).map(mixColumn))))

  private val currentKey = Mux(round.asBools(0), k1, k0)
  private val addKey = if (maskedKey) mixed ^ currentKey else Vec(mixed.updated(0, mixed(0) ^ currentKey(0)))
  private val expandedRc = Cat((0 to 15).map(B"000" ## rc(_)))
  private val addRc = Vec(addKey.updated(0, addKey(0) ^ expandedRc))

  sboxInp := Mux(io.input.valid, p0, addRc)

  if (maskedKey) {
    io.output.payload := sboxOut ^ wk
  } else {
    io.output.payload := Vec(sboxOut.updated(0, sboxOut(0) ^ wk(0)))
  }

}

object Midori64Syn extends App {
  val genOnly = args.contains("gen-only")


  // We build one variant of 2-share Midori64 that is intentionally insecure
  // to check the sensitivity of our testing.
  val designs = (2 to 4).map((_, false)) :+ (2, true)
  for ((numShares, insecureVariant) <- designs) {
    // That variant uses only PINI S-boxes, even wehen O-PINI is required.
    val suffix = if (insecureVariant) "_insecure" else ""
    val gen =
      Config.spinal
        .copy(netlistFileName = f"Midori64_${numShares}shares$suffix.v")
        .generateVerilog(Midori64(numShares, insecurelyUseOnlyPini = insecureVariant))
    if (!genOnly) {
      Config.dc.synthesizeVerilog(gen)
      Config.prolead.writeProleadConfig(gen, Config.dc.targetDirectory, Config.proleadPerf)
    }
  }
}

object Midori64Sim extends App {
  val vectors = Seq(
    CipherTestVector(
      key = BigInt("00000000000000000000000000000000", 16),
      plaintext = BigInt("0000000000000000", 16),
      expectedCiphertext = BigInt("3c9cceda2bbd449a", 16)
    ),
    CipherTestVector(
      key = BigInt("687ded3b3c85b3f35b1009863e2a8cbf", 16),
      plaintext = BigInt("42c20fd3b586879e", 16),
      expectedCiphertext = BigInt("66bcdc6270d901cd", 16)
    )
  )

  for (maskedKey <- Seq(true, false)) {
    for (numShares <- 2 to 4) {
      CipherSim.testAll(Config.sim, vectors)(Midori64(numShares, maskedKey))
    }
  }
  CipherSim.testAll(Config.sim, vectors)(Midori64(2, insecurelyUseOnlyPini = true))
}
