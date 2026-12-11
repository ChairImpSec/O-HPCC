package gadgets.hpcc

import gadgets.masked_mul._
import spinal.core._
import spinal.core.sim._

import scala.language.postfixOps
import scala.util.Random

object HPCCSim extends App {
  private val randomSamples = 5000

  for (width <- Seq(1, 2, 4); n <- 2 to 5) {
    val g = new HPCCSpec(
      numShares = n,
      numZ = 2,
      hasYPort = true,
      bitWidth = width bits,
      mul = GaloisField.mulForWidth(width),
      notion = SecurityNotion.OPini
    )
    Config.sim
      .compile(HPCC(g))
      .doSim(0) { dut =>
        SpinalInfo(s"Simulation of HPCC configuration: $g")
        dut.clockDomain.forkStimulus(period = 10)
        dut.clockDomain.waitActiveEdge()

        val totalBits = g.numShares * (g.numZ + 2) * g.bitWidth.value
        val exhaustiveBitLimit = if (width == 1) 20 else 16
        val exhaustive = totalBits <= exhaustiveBitLimit
        val samples = if (exhaustive) BigInt(1) << totalBits else BigInt(randomSamples)
        val random = new Random(0xc0ffeeL * totalBits + n)

        for (sample <- BigInt(0) until samples) {
          val assignment = if (exhaustive) sample else BigInt(totalBits, random)
          val aShares = Array.fill(g.numZ)(Array.fill(g.numShares)(BigInt(0)))
          val bShares = Array.fill(g.numShares)(BigInt(0))
          val cShares = Array.fill(g.numShares)(BigInt(0))

          var bitIdx = 0
          for (i <- 0 until g.numShares) {
            for (z <- 0 until g.numZ; bit <- 0 until g.bitWidth.value) {
              aShares(z)(i) |= ((assignment >> bitIdx) & 1) << bit
              bitIdx += 1
            }
            for (bit <- 0 until g.bitWidth.value) {
              bShares(i) |= ((assignment >> bitIdx) & 1) << bit
              bitIdx += 1
            }
            for (bit <- 0 until g.bitWidth.value) {
              cShares(i) |= ((assignment >> bitIdx) & 1) << bit
              bitIdx += 1
            }
          }

          for (i <- 0 until g.numShares) {
            for (z <- 0 until g.numZ) {
              dut.io.a(z)(i) #= aShares(z)(i)
            }
            dut.io.b(i) #= bShares(i)
            dut.io.c(i) #= cShares(i)
          }
          dut.io.random.randomize()

          dut.clockDomain.waitActiveEdge()
          dut.clockDomain.waitInactiveEdge()

          val a = aShares.map(_.reduce(_ ^ _))
          val b = bShares.reduce(_ ^ _)
          val c = cShares.reduce(_ ^ _)
          val modelY = GaloisFieldReference.mul(width, b, c)
          val modelZ = a.map(v => GaloisFieldReference.mul(width, v, modelY))

          val y = dut.io.y.map(_.toBigInt).reduce(_ ^ _)
          val z = dut.io.z.map(_.map(_.toBigInt).reduce(_ ^ _))
          for ((actual, model) <- z.zip(modelZ)) {
            assert(actual == model, f"Expected Z=$model but got $actual for width=$width")
          }
          assert(y == modelY, f"Expected Y=$modelY but got $y for width=$width")
        }
      }
  }
}
