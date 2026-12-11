package gadgets.hpc3_2

import gadgets.masked_mul.{GaloisField, GaloisFieldReference}
import spinal.core._
import spinal.core.sim._

import scala.language.postfixOps
import scala.util.Random

object HPC3_2Sim extends App {
  private val exhaustiveBitLimit = 18
  private val randomSamples = 10000

  for (width <- Seq(1, 2, 4); n <- 2 to 5) {
    val g = new HPC3_2Spec(numShares = n, bitWidth = width bits, mul = GaloisField.mulForWidth(width))
    Config.sim
      .compile(HPC3_2(g))
      .doSim(0) { dut =>
        SpinalInfo(s"Simulation of HPC3_2 configuration: $g")
        dut.clockDomain.forkStimulus(period = 10)
        dut.clockDomain.waitActiveEdge()

        val totalBits = g.numShares * 2 * g.bitWidth.value
        val exhaustive = totalBits <= exhaustiveBitLimit
        val samples = if (exhaustive) BigInt(1) << totalBits else BigInt(randomSamples)
        val random = new Random(0x5eedL * totalBits + n)

        for (sample <- BigInt(0) until samples) {
          val assignment = if (exhaustive) sample else BigInt(totalBits, random)
          val aShares = Array.fill(g.numShares)(BigInt(0))
          val bShares = Array.fill(g.numShares)(BigInt(0))

          var bitIdx = 0
          for (i <- 0 until g.numShares; bit <- 0 until g.bitWidth.value) {
            aShares(i) |= ((assignment >> bitIdx) & 1) << bit
            bitIdx += 1
            bShares(i) |= ((assignment >> bitIdx) & 1) << bit
            bitIdx += 1
          }

          for (i <- 0 until g.numShares) {
            dut.io.a(i) #= aShares(i)
            dut.io.b(i) #= bShares(i)
          }
          dut.io.randomR.randomize()
          dut.io.randomP.randomize()

          dut.clockDomain.waitActiveEdge()
          dut.clockDomain.waitInactiveEdge()

          val a = aShares.reduce(_ ^ _)
          val b = bShares.reduce(_ ^ _)
          val modelZ = GaloisFieldReference.mul(width, a, b)
          val z = dut.io.z.map(_.toBigInt).reduce(_ ^ _)
          assert(z == modelZ, f"Expected $modelZ but got $z for a=$a, b=$b, width=$width")
        }
      }
  }
}
