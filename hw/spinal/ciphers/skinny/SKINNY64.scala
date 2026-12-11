package ciphers.skinny

import ciphers.{Cipher, CipherSim, CipherTestVector}
import spinal.core._
import spinal.lib._

import scala.language.postfixOps

case class SKINNY64(numShares: Int, keyWidth: BitCount, maskedKey: Boolean = true)
    extends Cipher(numShares, maskedKey) {
  private val sboxes = Seq.tabulate(16)(SKINNY64Sbox(numShares, _))

  require(Seq(64, 128, 192).contains(keyWidth.value), "Only 64, 128, or 192 bit keys are supported!")

  private val numTweakeys = keyWidth.value / 64
  private val numRounds = numTweakeys match {
    case 1 => 32
    case 2 => 36
    case 3 => 40
  }

  override def totalRand: Int = sboxes.map(_.totalRand).sum
  override def keySize: BitCount = keyWidth
  override def stateSize: BitCount = 64 bits
  override def latency: CyclesCount = numRounds cycles

  private def shiftRowsPermutation(state: Bits) = {
    val permutation = Seq(0, 1, 2, 3, 7, 4, 5, 6, 10, 11, 8, 9, 13, 14, 15, 12)
    val chunks = state.subdivideIn(4 bits)
    Cat((0 to 15).map(i => permutation(15 - i)).map(idx => chunks(15 - idx)))
  }

  private def tweakeyPermutation(key: Bits) = {
    val permutation = Seq(9, 15, 8, 13, 10, 14, 12, 11, 0, 1, 2, 3, 4, 5, 6, 7)
    val chunks = key.subdivideIn(4 bits)
    Cat((0 to 15).map(i => permutation(15 - i)).map(idx => chunks(15 - idx)))
  }

  private var randIdx = 0
  for (i <- 0 until 16) {
    sboxes(i).io.random := io.random(randIdx, sboxes(i).totalRand bits)
    randIdx += sboxes(i).totalRand
  }

  private val lastRound = Bool()
  private val round = Counter(0 until numRounds, !lastRound)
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

  private val tweakeysIn = Vec(Vec(Bits(64 bits), if (maskedKey) numShares else 1), numTweakeys)
  private val tweakeysReg = Vec(Reg(Vec(Bits(64 bits), if (maskedKey) numShares else 1)), numTweakeys)
  private val tweakeys = Mux(round === 0, tweakeysIn, tweakeysReg)

  for (i <- 0 until numTweakeys) {
    tweakeysIn(i) := Vec(io.key.map(keyShare => keyShare.subdivideIn(64 bits).reverse(i)))

    val permuted = tweakeys(i).map(tweakeyPermutation)
    tweakeysReg(i) := Vec(permuted.map(share => {
      val chunks = share.subdivideIn(4 bits)
      val lfsr = i match {
        case 0 => chunks
        case 1 => chunks.map(c => c.rotateLeft(1) ^ (B"000" ## c(2)))
        case 2 => chunks.map(c => c.rotateRight(1) ^ (c(3) ## B"000"))
      }
      Cat(lfsr.drop(8)) ## Cat(chunks.dropRight(8))
    }))
  }

  private val subkey = tweakeys.map(key => Vec(key.map(_(63 downto 32)))).reduceBalancedTree(_ ^ _)

  private val rcReg = Reg(Bits(6 bits))
  private val rc = Mux(io.input.valid, B"000000", rcReg)
  rcReg := rc.rotateLeft(1) ^ rc(4).asBits(6 bits) ^ B"000001"

  private val sboxInp = Vec(Bits(64 bits), numShares)
  private val sboxOut = Vec(Bits(64 bits), numShares)

  for (i <- 0 until 16) {
    (sboxInp, sboxes(i).io.a).zipped.foreach((share, sinp) => sinp := share(i * 4 + 3 downto i * 4))
    (sboxOut, sboxes(i).io.b).zipped.foreach((share, sout) => share(i * 4 + 3 downto i * 4) := sout)
  }

  private val c0 = rc(3 downto 0)
  private val c1 = B(0, 2 bits) ## rc(5 downto 4)
  private val c2 = B(2, 4 bits)
  private val expandedRc = c0 ## B(0, 12 bits) ##
    c1 ## B(0, 12 bits) ##
    c2 ## B(0, 12 bits) ##
    B(0, 16 bits)

  private val addConstants = Vec(sboxOut.updated(0, sboxOut(0) ^ expandedRc))
  private val addRoundTweakey = if (maskedKey) {
    Vec((addConstants, subkey).zipped.map((s, k) => (s(63 downto 32) ^ k) ## s(31 downto 0)))
  } else {
    Vec(addConstants.updated(0, (addConstants(0)(63 downto 32) ^ subkey(0)) ## addConstants(0)(31 downto 0)))
  }
  private val shiftRows = Vec(addRoundTweakey.map(shiftRowsPermutation))
  private val mixColumns = Vec(shiftRows.map(share => {
    val rows = share.subdivideIn(4 slices)
    val mc3 = rows(3) ^ rows(1) ^ rows(0)
    val mc2 = rows(3)
    val mc1 = rows(2) ^ rows(1)
    val mc0 = rows(3) ^ rows(1)
    mc3 ## mc2 ## mc1 ## mc0
  }))

  sboxInp := Mux(io.input.valid, io.input.payload, mixColumns)
  io.output.payload := mixColumns
}

object SKINNY64Syn extends App {
  val genOnly = args.contains("gen-only")

  for (keyWidth <- Seq(128 bits, 64 bits, 192 bits)) {
    for (numShares <- 2 to 4) {
      val gen =
        Config.spinal
          .copy(netlistFileName = f"SKINNY64_${keyWidth.value}bits_${numShares}shares.v")
          .generateVerilog(SKINNY64(numShares, keyWidth))
      if (!genOnly) {
        Config.dc.synthesizeVerilog(gen)
        if (keyWidth == (128 bits) || keyWidth == (64 bits)) {
          Config.prolead.writeProleadConfig(gen, Config.dc.targetDirectory, Config.proleadPerf)
        }
      }
    }
  }

}

object SKINNY64Sim extends App {
  // https://github.com/inmcm/skinny_cipher/blob/master/Python/tests.py
  val vectors64_64 = Seq(
    CipherTestVector(
      key = BigInt("788ae30f0614c84a", 16),
      plaintext = BigInt("570463ff8f79fb26", 16),
      expectedCiphertext = BigInt("2af2af3c7267ca8c", 16)
    ),
    CipherTestVector(
      key = BigInt("b1b540d89ff9df70", 16),
      plaintext = BigInt("3e1c9d7d57844d8d", 16),
      expectedCiphertext = BigInt("1d29e6da4284a4ac", 16)
    ),
    CipherTestVector(
      key = BigInt("67592647689e147e", 16),
      plaintext = BigInt("fe2e8afaf1eddd3e", 16),
      expectedCiphertext = BigInt("d1a0877fae18a816", 16)
    ),
    CipherTestVector(
      key = BigInt("a19578e5f0daf102", 16),
      plaintext = BigInt("d7ae29d457bb6700", 16),
      expectedCiphertext = BigInt("85a1e1395c4ef8c5", 16)
    ),
    CipherTestVector(
      key = BigInt("377cc345a669ecd8", 16),
      plaintext = BigInt("0323f685d848e0ca", 16),
      expectedCiphertext = BigInt("a1293461a78d49ab", 16)
    ),
    CipherTestVector(
      key = BigInt("71a7f5b510018857", 16),
      plaintext = BigInt("a4ac2fb27f44bff0", 16),
      expectedCiphertext = BigInt("f8475e5450548fb6", 16)
    ),
    CipherTestVector(
      key = BigInt("2ab57d5ff39f33a0", 16),
      plaintext = BigInt("34caa532a86869a6", 16),
      expectedCiphertext = BigInt("5b2e95545edf83c1", 16)
    ),
    CipherTestVector(
      key = BigInt("5ba0004ee8200b49", 16),
      plaintext = BigInt("95aee9cf8c669c3c", 16),
      expectedCiphertext = BigInt("df2afe33d196e3d6", 16)
    ),
    CipherTestVector(
      key = BigInt("fa908b6c0ee91c7e", 16),
      plaintext = BigInt("b7a233901ef8b2cf", 16),
      expectedCiphertext = BigInt("f2a8289fedd38be3", 16)
    )
  )

  val vectors64_128 = Seq(
    CipherTestVector(
      key = BigInt("00000000000000000000000000000000", 16),
      plaintext = BigInt("0000000000000000", 16),
      expectedCiphertext = BigInt("65d7cff50b2bf5b8", 16)
    ),
    CipherTestVector(
      key = BigInt("ee7418c16edf6ab991b125b20d28a57a", 16),
      plaintext = BigInt("5d6f8605b4835657", 16),
      expectedCiphertext = BigInt("cd0f24faaf2d82ea", 16)
    ),
    CipherTestVector(
      key = BigInt("8a7d9b6cb63efe8b4b71dfc6cb7dd463", 16),
      plaintext = BigInt("7f5905ace2badc8e", 16),
      expectedCiphertext = BigInt("61891a50ecce6391", 16)
    ),
    CipherTestVector(
      key = BigInt("b78b7e4f950ecb006d05b6915db71e5f", 16),
      plaintext = BigInt("81a176c123e1884a", 16),
      expectedCiphertext = BigInt("6c5304477b5c3d08", 16)
    ),
    CipherTestVector(
      key = BigInt("fd54e948e8fbb4bf0c9d3c0862e56f77", 16),
      plaintext = BigInt("5570e988657c73ec", 16),
      expectedCiphertext = BigInt("a05cb84289318053", 16)
    ),
    CipherTestVector(
      key = BigInt("32075f65946eb94c0afd85fa9e2f47b9", 16),
      plaintext = BigInt("ee95492c973bf1da", 16),
      expectedCiphertext = BigInt("d9d14533fab3a39d", 16)
    ),
    CipherTestVector(
      key = BigInt("3a525de828670b68bd5b245d949f9993", 16),
      plaintext = BigInt("c1d64c9722ee7dcf", 16),
      expectedCiphertext = BigInt("002debb21cd8cf7f", 16)
    ),
    CipherTestVector(
      key = BigInt("2aa2e452c711b4dfd1c08511cc28f468", 16),
      plaintext = BigInt("fe843a52b648f664", 16),
      expectedCiphertext = BigInt("1db4a169340fd345", 16)
    ),
    CipherTestVector(
      key = BigInt("55056cd4bb830feb5b9a08974f7e92bd", 16),
      plaintext = BigInt("a4bab34ccd666322", 16),
      expectedCiphertext = BigInt("3a9eaa4f3330dd18", 16)
    ),
    CipherTestVector(
      key = BigInt("22bcfbf52c847161cffcdd6c98954fa1", 16),
      plaintext = BigInt("7af409b23686415b", 16),
      expectedCiphertext = BigInt("bf1a4873b960cb83", 16)
    )
  )

  val vectors64_192 = Seq(
    CipherTestVector(
      key = BigInt("13ada9e39daf44cafc39cac5365d894cdab87554a200ca6a", 16),
      plaintext = BigInt("22b35a0373ac23de", 16),
      expectedCiphertext = BigInt("d6f7dc775961e885", 16)
    ),
    CipherTestVector(
      key = BigInt("7dc6df1ab72637a27413a66999f10a7d9a0bbd43c04ca9f1", 16),
      plaintext = BigInt("d69bbe6ae0b4d04b", 16),
      expectedCiphertext = BigInt("0785bda68632d52e", 16)
    ),
    CipherTestVector(
      key = BigInt("d3868ff8a41e810ee5a181309c47770cad5ee908e65ac330", 16),
      plaintext = BigInt("2c2d5cef9eac7d94", 16),
      expectedCiphertext = BigInt("34f931ec9db8e092", 16)
    ),
    CipherTestVector(
      key = BigInt("92e9e03d841a89d2d64847978145dcda0796109b5737466a", 16),
      plaintext = BigInt("65c61b910bdc41df", 16),
      expectedCiphertext = BigInt("9e7e9d6ae078ecc1", 16)
    ),
    CipherTestVector(
      key = BigInt("2f0cb776e5f2fb4da32fb87a6e7b3dbb0950bc9dfd569dcb", 16),
      plaintext = BigInt("a232ecbb4dac5e25", 16),
      expectedCiphertext = BigInt("aa08e3a459e21559", 16)
    ),
    CipherTestVector(
      key = BigInt("545be745023497c32981588278c97f2b03859c4a487fd7a7", 16),
      plaintext = BigInt("70e2f3adc50c0cb0", 16),
      expectedCiphertext = BigInt("b6ecf3c011d1d731", 16)
    ),
    CipherTestVector(
      key = BigInt("e28552d15c220dd1595752a97863c31b096f3d79834744a3", 16),
      plaintext = BigInt("8265ff649b7afc2c", 16),
      expectedCiphertext = BigInt("2717bb5a2a5969b8", 16)
    ),
    CipherTestVector(
      key = BigInt("adc6c27cd936476969171d8aadd5fe03350e3cef9d701975", 16),
      plaintext = BigInt("1dedd798848ff3de", 16),
      expectedCiphertext = BigInt("a649d5bafb28407e", 16)
    ),
    CipherTestVector(
      key = BigInt("05b159faf643ff1e7d9c4ac98886ce50e1987a7e8cb54e75", 16),
      plaintext = BigInt("cfeea916b6ca236b", 16),
      expectedCiphertext = BigInt("25c9a7aa2e6bd2ad", 16)
    )
  )

  for (maskedKey <- Seq(true, false)) {
    for (numShares <- 2 to 4) {
      CipherSim.testAll(Config.sim, vectors64_64)(SKINNY64(numShares, 64 bits, maskedKey))
      CipherSim.testAll(Config.sim, vectors64_128)(SKINNY64(numShares, 128 bits, maskedKey))
      CipherSim.testAll(Config.sim, vectors64_192)(SKINNY64(numShares, 192 bits, maskedKey))
    }
  }
}
