package gadgets.hpc4

import spinal.core._
import spinal.core.sim._

import scala.language.postfixOps

object HPC4Sim extends App {
  for (n <- 2 to 5) {
    val g = new HPC4Spec(numShares = n)
    Config.sim
      .compile(HPC4(g))
      .doSim(0) { dut =>
        SpinalInfo(s"Exhaustive simulation of HPC4 configuration: $g")
        dut.clockDomain.forkStimulus(period = 10)
        dut.clockDomain.waitActiveEdge()

        val totalBits = g.numShares * 3
        val allOnes = (BigInt(1) << totalBits) - 1

        for (assignment <- BigInt(0) to allOnes) {
          var bitIdx = 0

          var a = 0
          var b = 0
          for (i <- 0 until g.numShares) {
            dut.io.a(i) #= (assignment >> bitIdx) & 1
            a ^= ((assignment >> bitIdx) & 1).toInt
            bitIdx += 1

            dut.io.b(i) #= (assignment >> bitIdx) & 1
            b ^= ((assignment >> bitIdx) & 1).toInt
            bitIdx += 1
          }
          dut.io.randomR.randomize()
          dut.io.randomP.randomize()

          dut.clockDomain.waitActiveEdge()
          dut.clockDomain.waitInactiveEdge()

          val z = dut.io.z.map(_.toBigInt).reduce(_ ^ _)
          val model_z = a & b
          assert(z == model_z, f"Expected $model_z but got $z")
        }
      }
  }
}
