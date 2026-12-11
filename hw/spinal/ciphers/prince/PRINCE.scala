package ciphers.prince

import ciphers.{Cipher, CipherSim, CipherTestVector}
import spinal.core._
import spinal.lib._

import scala.language.postfixOps

object PRINCE {
  def shiftRows(state: Bits, inverse: Boolean = false): Bits = {
    // This permutation is given in Section 3.3 of the PRINCE paper.
    // However, nibble "0" actually refers to the leftmost nibble.
    val permutation = Seq(0, 5, 10, 15, 4, 9, 14, 3, 8, 13, 2, 7, 12, 1, 6, 11)
    val chunks = state.subdivideIn(4 bits)
    if (inverse) {
      Cat((0 to 15).map(i => permutation.indexOf(15 - i)).map(idx => chunks(15 - idx)))
    } else {
      Cat((0 to 15).map(i => permutation(15 - i)).map(idx => chunks(15 - idx)))
    }
  }

  def transformForSboxInverse(state: Bits, shareIdx: Int): Bits = {
    val cnst = if (shareIdx == 0) True else False
    val out = Bits(4 bits)
    out(0) := state(1) ^ cnst
    out(1) := state(0) ^ state(1) ^ state(2)
    out(2) := state(3) ^ cnst
    out(3) := state(2)
    out
  }

  def roundConstant(round: UInt): Bits = round.mux(
    1 -> Bits(64 bits).getZero,
    2 -> B"64'h13198A2E03707344",
    3 -> B"64'hA4093822299F31D0",
    4 -> B"64'h082EFA98EC4E6C89",
    5 -> B"64'h452821E638D01377",
    6 -> B"64'hBE5466CF34E90C6C",
    7 -> B"64'h0000000000000000",
    8 -> B"64'h7EF84F78FD955CB1",
    9 -> B"64'h85840851F1AC43AA",
    10 -> B"64'hC882D32F25323C54",
    11 -> B"64'h64A51195E0E3610D",
    12 -> B"64'hd3b5a399ca0c2399",
    13 -> B"64'hc0ac29b7c97c50dd",
    default -> B"64'h0000000000000000"
  )
}

case class PRINCE(numShares: Int, maskedKey: Boolean = true) extends Cipher(numShares, maskedKey) {
  val roundInst = Round(numShares, maskedKey)

  override def totalRand: Int = roundInst.totalRand
  override def keySize: BitCount = 128 bits
  override def stateSize: BitCount = 64 bits
  override def latency: CyclesCount = 13 cycles

  roundInst.io.random := io.random

  private val lastRound = Bool()
  private val round = Counter(1 to 13, !lastRound)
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

  private val bufferedValid = RegNext(io.input.valid)
  // hack: We require the Flow to provide the payload one cycle _after_ the input is marked as valid.
  private val bufferedPayload = io.input.payload

  private val k0 = Vec(io.key.map(_(127 downto 64)))
  private val k1 = Vec(io.key.map(_(63 downto 0)))
  private val k0Prime = Vec(k0.map(share => share.rotateRight(1) ^ (share |>> 63)))
  roundInst.io.k1 := k1

  private val keyAddBefore =
    if (maskedKey) bufferedPayload ^ k0
    else Vec(bufferedPayload.updated(0, bufferedPayload(0) ^ k0(0)))

  private val shiftRowsInverseBefore = Vec(keyAddBefore.map(PRINCE.shiftRows(_, inverse = true)))

  private val keyAddAfter =
    if (maskedKey) roundInst.io.finalState ^ k0Prime
    else Vec(roundInst.io.finalState.updated(0, roundInst.io.finalState(0) ^ k0Prime(0)))

  io.output.payload := keyAddAfter

  roundInst.io.state := Mux(bufferedValid, shiftRowsInverseBefore, roundInst.io.next)
  roundInst.io.rc := PRINCE.roundConstant(round)
  roundInst.io.forward := RegNext(io.input.valid || round < 6)
  roundInst.io.backward := RegNext(round > 6 && !io.input.valid)
}

object PRINCESyn extends App {
  val genOnly = args.contains("gen-only")

  for (numShares <- 2 to 4) {
    val gen =
      Config.spinal
        .copy(netlistFileName = f"PRINCE_${numShares}shares.v")
        .generateVerilog(PRINCE(numShares))
    if (!genOnly) {
      Config.dc.synthesizeVerilog(gen)
      Config.prolead.writeProleadConfig(gen, Config.dc.targetDirectory, Config.proleadPerf)
    }
  }
}

object PRINCESim extends App {
  val vectors = Seq(
    CipherTestVector(
      key = BigInt("00000000000000000000000000000000", 16),
      plaintext = BigInt("0000000000000000", 16),
      expectedCiphertext = BigInt("818665aa0d02dfda", 16)
    ),
    CipherTestVector(
      key = BigInt("00000000000000000000000000000000", 16),
      plaintext = BigInt("ffffffffffffffff", 16),
      expectedCiphertext = BigInt("604ae6ca03c20ada", 16)
    ),
    CipherTestVector(
      key = BigInt("ffffffffffffffff0000000000000000", 16),
      plaintext = BigInt("0000000000000000", 16),
      expectedCiphertext = BigInt("9fb51935fc3df524", 16)
    ),
    CipherTestVector(
      key = BigInt("0000000000000000ffffffffffffffff", 16),
      plaintext = BigInt("0000000000000000", 16),
      expectedCiphertext = BigInt("78a54cbe737bb7ef", 16)
    ),
    CipherTestVector(
      key = BigInt("0000000000000000fedcba9876543210", 16),
      plaintext = BigInt("0123456789abcdef", 16),
      expectedCiphertext = BigInt("ae25ad3ca8fa9ccf", 16)
    )
  )

  for (maskedKey <- Seq(true, false)) {
    for (numShares <- 2 to 3) {
      CipherSim.testAll(Config.sim, vectors)(PRINCE(numShares, maskedKey))
    }
  }
}
