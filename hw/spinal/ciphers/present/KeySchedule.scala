package ciphers.present

import spinal.core._

import scala.language.postfixOps

case class KeySchedule(numShares: Int, maskedKey: Boolean, keyWidth: BitCount) extends Component {
  private val mks = maskedKey generate MaskedKeySchedule(numShares, keyWidth)
  private val uks = !maskedKey generate UnmaskedKeySchedule(keyWidth)

  val totalRand = if (maskedKey) mks.totalRand else 0
  val io = new Bundle {
    val round = in UInt (5 bits)
    val key = in Vec (Bits(keyWidth), if (maskedKey) numShares else 1)
    val random = in Bits (totalRand bits)
    val roundkey = out Vec (Bits(64 bits), numShares)
  }

  if (maskedKey) {
    mks.io.round := io.round
    mks.io.key := io.key
    mks.io.random := io.random
    io.roundkey := mks.io.roundkey
  } else {
    uks.io.round := io.round
    uks.io.key := io.key(0)
    io.roundkey(0) := uks.io.roundkey
    for (i <- 1 until numShares) {
      io.roundkey(i) := io.roundkey(i).getZero
    }
  }
}

case class MaskedKeySchedule(numShares: Int, keyWidth: BitCount) extends Component {
  require(keyWidth == (80 bits) || keyWidth == (128 bits), "Only 80 or 128 bit keys are supported!")

  private val sbox1 = PRESENTSbox(numShares, 1)
  private val sbox2 = if (keyWidth == (128 bits)) Some(PRESENTSbox(numShares, 1)) else None

  val totalRand = sbox1.totalRand + (if (keyWidth == (128 bits)) sbox2.get.io.random.getWidth else 0)
  val io = new Bundle {
    val round = in UInt (5 bits)
    val key = in Vec (Bits(keyWidth), numShares)
    val random = in Bits (totalRand bits)
    val roundkey = out Vec (Bits(64 bits), numShares)
  }

  sbox1.io.random := io.random(0, sbox1.totalRand bits)

  private val nextState = Vec(Bits(keyWidth), numShares)
  private val isFirstRound = io.round === 1
  private val stateIn = Mux(isFirstRound, io.key, nextState)

  private val rotated = stateIn map (_.rotateLeft(61))

  (rotated, sbox1.io.a).zipped.foreach((share, sinp) => sinp := share(keyWidth.value - 1 downto keyWidth.value - 4))
  if (sbox2.nonEmpty) {
    (rotated, sbox2.get.io.a).zipped.foreach((share, sinp) =>
      sinp := share(keyWidth.value - 5 downto keyWidth.value - 8)
    )
  }

  private val xorOffset = if (keyWidth == (128 bits)) 62 else 15
  private val xorSlice = rotated.map(_(xorOffset + 4 downto xorOffset))
  private val xor = Vec(xorSlice.updated(0, xorSlice(0) ^ io.round.asBits))
  private val regXor = RegNext(xor)

  if (keyWidth == (128 bits)) {
    sbox2.get.io.random := io.random(sbox1.io.random.getWidth, sbox2.get.totalRand bits)
    val regRotHigh = rotated.map(share => RegNext(share(119 downto 67)))
    val regRotLow = rotated.map(share => RegNext(share(61 downto 0)))
    for (shareIdx <- 0 until numShares) {
      nextState(shareIdx) := sbox1.io.b(shareIdx) ##
        sbox2.get.io.b(shareIdx) ##
        regRotHigh(shareIdx) ##
        regXor(shareIdx) ##
        regRotLow(shareIdx)
    }
  } else {
    val regRotHigh = rotated.map(share => RegNext(share(75 downto 20)))
    val regRotLow = rotated.map(share => RegNext(share(14 downto 0)))
    for (shareIdx <- 0 until numShares) {
      nextState(shareIdx) := sbox1.io.b(shareIdx) ##
        regRotHigh(shareIdx) ##
        regXor(shareIdx) ##
        regRotLow(shareIdx)
    }
  }

  (stateIn, io.roundkey).zipped.foreach((s, o) => o := s(keyWidth.value - 1 downto keyWidth.value - 64))
}

case class UnmaskedSbox() extends Component {
  val io = new Bundle {
    val a = in Bits (4 bits)
    val b = out Bits (4 bits)
  }
  val sBoxValues = List(0xc, 0x5, 0x6, 0xb, 0x9, 0x0, 0xa, 0xd, 0x3, 0xe, 0xf, 0x8, 0x4, 0x7, 0x1, 0x2)
  val sBoxLUT = Vec(sBoxValues.map(v => B(v, 4 bits)))
  val combOut = sBoxLUT(io.a.asUInt)
  io.b := RegNext(combOut)
}

case class UnmaskedKeySchedule(keyWidth: BitCount) extends Component {
  require(keyWidth == (80 bits) || keyWidth == (128 bits), "Only 80 or 128 bit keys are supported!")

  val io = new Bundle {
    val round = in UInt (5 bits)
    val key = in Bits (keyWidth)
    val roundkey = out Bits (64 bits)
  }

  private val sbox1 = UnmaskedSbox()
  private val sbox2 = if (keyWidth == (128 bits)) Some(UnmaskedSbox()) else None

  private val nextState = Bits(keyWidth)
  private val isFirstRound = io.round === 1
  private val stateIn = Mux(isFirstRound, io.key, nextState)

  private val rotated = stateIn.rotateLeft(61)

  sbox1.io.a := rotated(keyWidth.value - 1 downto keyWidth.value - 4)
  if (sbox2.nonEmpty) {
    sbox2.get.io.a := rotated(keyWidth.value - 5 downto keyWidth.value - 8)
  }

  private val xorOffset = if (keyWidth == (128 bits)) 62 else 15
  private val xor = RegNext(rotated(xorOffset + 4 downto xorOffset) ^ io.round.asBits)

  if (keyWidth == (128 bits)) {
    nextState := sbox1.io.b ## sbox2.get.io.b ## RegNext(rotated(119 downto 67)) ## xor ## RegNext(rotated(61 downto 0))
  } else {
    nextState := sbox1.io.b ## RegNext(rotated(75 downto 20)) ## xor ## RegNext(rotated(14 downto 0))
  }
  io.roundkey := stateIn(keyWidth.value - 1 downto keyWidth.value - 64)
}
