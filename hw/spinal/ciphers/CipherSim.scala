package ciphers

import spinal.core._
import spinal.core.sim._

import scala.language.postfixOps
import scala.util.Random

case class CipherTestVector(
    key: BigInt,
    plaintext: BigInt,
    expectedCiphertext: BigInt
)

object CipherSim {
  private def makeShares(value: BigInt, bitWidth: BitCount, numShares: Int): Array[BigInt] = {
    val shares = new Array[BigInt](numShares)
    var currentXor = BigInt(0)

    for (i <- 0 until numShares - 1) {
      val mask = BigInt(bitWidth.value, Random)
      shares(i) = mask
      currentXor ^= mask
    }
    shares(numShares - 1) = value ^ currentXor
    shares
  }

  def testAll(
      cfg: SpinalSimConfig,
      vectors: Seq[CipherTestVector],
      repeatEachVectorCount: Int = 100
  )(top: => Cipher): Unit = {
    cfg.compile(top).doSim { dut =>
      dut.io.input.valid #= false
      dut.clockDomain.forkStimulus(period = 10)
      dut.clockDomain.onActiveEdges {
        dut.io.random.randomize()
      }
      for ((vector, i) <- vectors.zipWithIndex) {
        for (_ <- 0 until repeatEachVectorCount) {
          val keyShares = makeShares(vector.key, dut.keySize, dut.io.key.size)
          val inputShares = makeShares(vector.plaintext, dut.stateSize, dut.io.input.payload.size)
          (dut.io.key, keyShares).zipped.foreach(_ #= _)
          (dut.io.input.payload, inputShares).zipped.foreach(_ #= _)
          dut.io.input.valid #= true
          dut.clockDomain.waitSampling()
          dut.io.input.valid #= false
          // Let the combinational logic settle after the edge before reading outputs.
          dut.clockDomain.waitInactiveEdge()
          for (cycle <- BigInt(0) until dut.latency) {
            assert(!dut.io.output.valid.toBoolean, s"valid went high too early on cycle $cycle")
            dut.clockDomain.waitSampling()
          }
          assert(dut.io.output.valid.toBoolean, s"expected valid to be true after ${dut.latency}")
          val actualCiphertext = dut.io.output.payload.map(_.toBigInt).reduce(_ ^ _)
          val actualCiphertextHex = actualCiphertext.toString(16).reverse.padTo(dut.stateSize.value / 4, '0').reverse
          assert(
            actualCiphertext == vector.expectedCiphertext,
            s"test vector $i failed, got ciphertext $actualCiphertextHex"
          )
        }
      }
    }
  }
}
