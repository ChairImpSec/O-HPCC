package ciphers.present

import ciphers.{Cipher, CipherSim, CipherTestVector}
import spinal.core._
import spinal.lib._

import scala.language.postfixOps

case class PRESENT(numShares: Int, keyWidth: BitCount = 80 bits, maskedKey: Boolean = true)
    extends Cipher(numShares, maskedKey) {
  private val sboxes = Seq.tabulate(16)(PRESENTSbox(numShares, _))
  private val ks = KeySchedule(numShares, maskedKey, keyWidth)

  override def totalRand: Int = sboxes.map(_.totalRand).sum + ks.totalRand
  override def keySize: BitCount = keyWidth
  override def stateSize: BitCount = 64 bits
  override def latency: CyclesCount = 31 cycles

  private def pFunction(i: Int): Int = {
    if (i == 63) 63
    else (i * 16) % 63
  }

  private var randIdx = 0
  for (i <- 0 until 16) {
    sboxes(i).io.random := io.random(randIdx, sboxes(i).totalRand bits)
    randIdx += sboxes(i).totalRand
  }
  ks.io.random := io.random(randIdx, ks.totalRand bits)
  randIdx += ks.totalRand

  private val lastRound = Bool()
  private val round = Counter(2 to 31, !lastRound)
  round.value.removeInitAssignments()
  lastRound := round.willOverflowIfInc

  private val validReg = Reg(Bool())
  when(io.input.valid) {
    round.clear()
    validReg := False
  } otherwise {
    validReg := lastRound
  }
  io.output.valid := validReg & RegNext(!validReg)

  ks.io.round := Mux(io.input.valid, U(1, 5 bits), round.value)
  ks.io.key := io.key

  private val sboxInp = Vec(Bits(64 bits), numShares)
  private val sboxOut = Vec(Bits(64 bits), numShares)

  for (i <- 0 until 16) {
    (sboxInp, sboxes(i).io.a).zipped.foreach((share, sinp) => sinp := share(i * 4 + 3 downto i * 4))
    (sboxOut, sboxes(i).io.b).zipped.foreach((share, sout) => share(i * 4 + 3 downto i * 4) := sout)
  }

  private val pLayerOut = Vec(Bits(64 bits), numShares)
  for (shareIdx <- 0 until numShares) {
    for (i <- 0 until 64) {
      pLayerOut(shareIdx)(pFunction(i)) := sboxOut(shareIdx)(i)
    }
  }

  private val stateFeedback = Mux(io.input.valid, io.input.payload, pLayerOut)

  sboxInp := stateFeedback ^ ks.io.roundkey
  io.output.payload := pLayerOut ^ ks.io.roundkey
}

object PRESENTSyn extends App {
  val genOnly = args.contains("gen-only")

  for (nBit <- Seq(80, 128)) {
    for (numShares <- 2 to 4) {
      val gen =
        Config.spinal
          .copy(netlistFileName = f"PRESENT_${nBit}bits_${numShares}shares.v")
          .generateVerilog(PRESENT(numShares, nBit bits))
      if (!genOnly) {
        Config.dc.synthesizeVerilog(gen)
        if (nBit == 80) {
          Config.prolead.writeProleadConfig(gen, Config.dc.targetDirectory, Config.proleadPerf)
        }
      }
    }
  }
}

object PRESENTSim extends App {
  val vectors = Seq(
    CipherTestVector(
      key = BigInt("00000000000000000000", 16),
      plaintext = BigInt("0000000000000000", 16),
      expectedCiphertext = BigInt("5579C1387B228445", 16)
    ),
    CipherTestVector(
      key = BigInt("FFFFFFFFFFFFFFFFFFFF", 16),
      plaintext = BigInt("0000000000000000", 16),
      expectedCiphertext = BigInt("E72C46C0F5945049", 16)
    ),
    CipherTestVector(
      key = BigInt("00000000000000000000", 16),
      plaintext = BigInt("FFFFFFFFFFFFFFFF", 16),
      expectedCiphertext = BigInt("A112FFC72F68417B", 16)
    ),
    CipherTestVector(
      key = BigInt("FFFFFFFFFFFFFFFFFFFF", 16),
      plaintext = BigInt("FFFFFFFFFFFFFFFF", 16),
      expectedCiphertext = BigInt("3333DCD3213210D2", 16)
    )
  )

  for (maskedKey <- Seq(true, false)) {
    for (numShares <- 2 to 4) {
      CipherSim.testAll(Config.sim, vectors)(PRESENT(numShares, 80 bits, maskedKey))
    }
  }
}
