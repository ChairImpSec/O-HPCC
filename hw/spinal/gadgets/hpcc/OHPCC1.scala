package gadgets.hpcc

import spinal.core._

import scala.language.postfixOps

case class OHPCC1(g: HPCCSpec) extends Component {
  require(g.numShares == 2, "OHPCC1 must be instantiated for 2 shares")
  val io = HPCCIo(g)

  private val masks = new Area {
    val beta = io.nextRandom
    val betaPrime = io.nextNRandom(2)
    val sigma = io.nextRandom
    val sigmaPrime = io.nextNRandom(2)
    val tau = io.nextRandom
    val tauPrime = io.nextNRandom(2)
    val theta = io.nextNRandom(g.numZ)
    val thetaPrime = io.nextNRandom(g.numZ)
    val kappa = g.hasYPort generate io.nextRandom
    val kappaPrime = g.hasYPort generate io.nextRandom
  }

  val pipelined = new Area {
    val a = RegNext(io.a)
    val b = RegNext(io.b)
    val c = RegNext(io.c)
  }

  private val blinded = new Area {
    val b = (0 to 1) map (i => RegNext(io.b(i) ^ masks.beta ^ masks.betaPrime(1 - i)))
    val c = (0 to 1) map (i => RegNext(io.c(i) ^ masks.sigma ^ masks.sigmaPrime(1 - i)))
    val bc = (0 to 1) map (i => RegNext(g.mul(io.b(i), io.c(i)) ^ masks.tau ^ masks.tauPrime(1 - i)))
  }

  private val partial_z = (0 to 1).map { i =>
    g.mul(pipelined.b(i), pipelined.c(i) ^ blinded.c(1 - i)) ^
      g.mul(pipelined.c(i), blinded.b(1 - i)) ^
      blinded.bc(1 - i)
  }

  private val partial_corr_theta = (0 to 1).map { i =>
    g.mul(io.b(i), masks.sigma) ^
      g.mul(io.c(i), masks.beta) ^
      masks.tau
  }

  private val partial_corr_thetaPrime = (0 to 1).map { i =>
    g.mul(io.b(i), masks.sigmaPrime(i)) ^
      g.mul(io.c(i), masks.betaPrime(i)) ^
      masks.tauPrime(i)
  }

  for (n <- 0 until g.numZ) {
    for (i <- 0 to 1) {
      val corr_theta = RegNext(g.mul(io.a(n)(i), partial_corr_theta(i)) ^ masks.theta(n))
      val corr_thetaPrime = RegNext(g.mul(io.a(n)(i), partial_corr_thetaPrime(i)) ^ masks.thetaPrime(n))
      io.z(n)(i) := g.mul(pipelined.a(n)(i), partial_z(i)) ^ corr_theta ^ corr_thetaPrime
    }
  }

  g.hasYPort generate {
    io.y(0) := partial_z(0) ^
      RegNext(partial_corr_theta(0) ^ masks.kappa) ^
      RegNext(partial_corr_thetaPrime(0) ^ masks.kappaPrime)
    io.y(1) := RegNext(masks.kappa ^ masks.kappaPrime)
  }
}
