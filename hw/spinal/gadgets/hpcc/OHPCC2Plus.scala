package gadgets.hpcc

import spinal.core._
import spinal.lib._

import scala.language.postfixOps

case class OHPCC2PlusMasks(g: HPCCSpec, hpcc: HPCCIo) extends HPCCMasks(g, hpcc) {
  val beta = new3D
  val betaHat = new3D
  val betaPrime = new3D
  val betaPrimeHat = new3D
  val sigma = new3D
  val sigmaHat = new3D
  val sigmaPrime = new3D
  val sigmaPrimeHat = new3D
  val epsilon = new3D
  val epsilonPrime = new3D
  val epsilon2Prime = new3D
  val tau = new3D
  val tauPrime = new3D
  val tau2Prime = new3D
  val theta = Vec(new2D, g.numZ)
  val thetaPrime = Vec(new2D, g.numZ)
  val theta2Prime = Vec(new2D, g.numZ)
  val theta3Prime = Vec(new2D, g.numZ)
  val kappa = Vec(g.F, g.numShares)
  val kappaPrime = Vec(g.F, g.numShares)
  val kappa2Prime = Vec(g.F, g.numShares)
  val kappa3Prime = Vec(g.F, g.numShares)

  beta := createSymmetric3DMatrix(swapOn3rdDim = false)
  betaHat := createSymmetric3DMatrix(swapOn3rdDim = true)
  betaPrime := createSymmetric3DMatrix(swapOn3rdDim = false)
  betaPrimeHat := createSymmetric3DMatrix(swapOn3rdDim = true)
  sigma := createSymmetric3DMatrix(swapOn3rdDim = true)
  sigmaHat := createSymmetric3DMatrix(swapOn3rdDim = false)
  sigmaPrime := createSymmetric3DMatrix(swapOn3rdDim = true)
  sigmaPrimeHat := createSymmetric3DMatrix(swapOn3rdDim = false)
  epsilon := createSymmetric3DMatrix(swapOn3rdDim = true)
  epsilonPrime := createSymmetric3DMatrix(swapOn3rdDim = false)
  epsilon2Prime := create3DMatrix
  tau := createSymmetric3DMatrix(swapOn3rdDim = false)
  tauPrime := createSymmetric3DMatrix(swapOn3rdDim = true)
  tau2Prime := create3DMatrix

  for (i <- 0 until g.numZ) {
    theta(i) := createSymmetric2DMatrix
    thetaPrime(i) := createSymmetric2DMatrix
    theta2Prime(i) := createSymmetric2DMatrix
    theta3Prime(i) := createSymmetric2DMatrix
  }
  for (i <- 1 until g.numShares) {
    if (g.hasYPort) {
      kappa(i) := hpcc.nextRandom
      kappaPrime(i) := hpcc.nextRandom
      kappa2Prime(i) := hpcc.nextRandom
      kappa3Prime(i) := hpcc.nextRandom
    }
  }
}

case class OHPCC2Plus(g: HPCCSpec) extends Component {
  require(g.numShares > 2, "OHPCC2Plus must be instantiated for at least 3 shares")
  val io = HPCCIo(g)

  private val masks = OHPCC2PlusMasks(g, io)

  private def distinct1D(skips: Int*) = (0 until g.numShares).filterNot(skips.contains)

  private def distinct2D(skips: Int*) = for {
    j <- 0 until g.numShares
    if !skips.contains(j)
    k <- 0 until g.numShares
    if !skips.contains(k) && j != k
  } yield (j, k)

  private def kTilde(i: Int, j: Int): Int = {
    val next = (j + 1) % g.numShares
    if (next == i) (j + 2) % g.numShares else next
  }

  private val pipelined = new Area {
    val a = RegNext(io.a)
    val b = RegNext(io.b)
    val c = RegNext(io.c)
  }

  private val blinded = new Area {
    val b = Vec(Vec(Vec(g.F, g.numShares), g.numShares), g.numShares)
    val c = Vec(Vec(Vec(g.F, g.numShares), g.numShares), g.numShares)
    for (i <- 0 until g.numShares) {
      for ((j, k) <- distinct2D(i)) {
        b(i)(j)(k) := RegNext(
          io.b(j)
            ^ masks.beta(i)(j)(k)
            ^ masks.betaHat(i)(j)(k)
            ^ masks.betaPrime(i)(j)(k)
            ^ masks.betaPrimeHat(i)(j)(k)
        )
        c(i)(j)(k) := RegNext(
          io.c(k)
            ^ masks.sigma(i)(j)(k)
            ^ masks.sigmaHat(i)(j)(k)
            ^ masks.sigmaPrime(i)(j)(k)
            ^ masks.sigmaPrimeHat(i)(j)(k)
        )
      }
    }
  }

  private val partial_z = for (i <- 0 until g.numShares) yield {
    val b_2dom_part = distinct1D(i)
      .map(j => blinded.b(i)(j)(kTilde(i, j)))
      .reduceBalancedTree(_ ^ _)

    val c_2dom_part = distinct1D(i)
      .map(j => blinded.c(i)(kTilde(i, j))(j))
      .reduceBalancedTree(_ ^ _)

    val cross_part = distinct2D(i)
      .map { case (j, k) => g.mul(blinded.b(i)(j)(k), blinded.c(i)(j)(k)) }
      .reduceBalancedTree(_ ^ _)

    g.mul(pipelined.b(i), pipelined.c(i) ^ c_2dom_part) ^
      g.mul(pipelined.c(i), b_2dom_part) ^
      cross_part
  }

  private val partial_corr = for (i <- 0 until g.numShares) yield {
    val tau_corr = distinct2D(i)
      .map {
        case (j, k) => {
          val corr_b =
            g.mul(
              io.b(j) ^ masks.betaPrime(i)(j)(k) ^ masks.betaPrimeHat(i)(j)(k),
              masks.sigmaPrime(i)(j)(k) ^ masks.sigmaPrimeHat(i)(j)(k)
            )
          val corr_c = g.mul(
            io.c(j) ^ masks.sigma(i)(k)(j) ^ masks.sigmaHat(i)(k)(j),
            masks.betaPrime(i)(k)(j) ^ masks.betaPrimeHat(i)(k)(j)
          )
          val tau_3dom = corr_b ^ corr_c ^ masks.tau(i)(j)(k) ^ masks.tauPrime(i)(j)(k) ^ masks.tau2Prime(i)(j)(k)
          if (k == kTilde(i, j)) {
            val same_domain_mul = g.mul(io.b(j), io.c(j))
            RegNext(tau_3dom ^ same_domain_mul)
          } else {
            RegNext(tau_3dom)
          }
        }
      }
      .reduceBalancedTree(_ ^ _)

    val epsilon_corr = distinct2D(i)
      .map {
        case (j, k) => {
          val corr_b = g.mul(
            io.b(j) ^ masks.beta(i)(j)(k) ^ masks.betaHat(i)(j)(k),
            masks.sigma(i)(j)(k) ^ masks.sigmaHat(i)(j)(k)
          )
          val corr_c = g.mul(
            io.c(j) ^ masks.sigmaPrime(i)(k)(j) ^ masks.sigmaPrimeHat(i)(k)(j),
            masks.beta(i)(k)(j) ^ masks.betaHat(i)(k)(j)
          )
          RegNext(
            corr_b ^ corr_c ^ masks.epsilon(i)(j)(k) ^ masks.epsilonPrime(i)(j)(k) ^ masks.epsilon2Prime(i)(j)(k)
          )
        }
      }
      .reduceBalancedTree(_ ^ _)

    tau_corr ^ epsilon_corr
  }

  private val partial_inner_theta_corr = Vec(Vec(g.F, g.numShares), g.numShares)
  private val partial_inner_thetaPrime_corr = Vec(Vec(g.F, g.numShares), g.numShares)
  private val partial_inner_theta2Prime_corr = Vec(Vec(g.F, g.numShares), g.numShares)
  private val partial_inner_theta3Prime_corr = Vec(Vec(g.F, g.numShares), g.numShares)
  for {
    i <- 0 until g.numShares
    j <- 0 until g.numShares
    if i != j
  } {
    {
      val corr_two_dom_b = g.mul(io.b(i), masks.sigma(i)(kTilde(i, j))(j))
      val corr_two_dom_c = g.mul(io.c(i), masks.beta(i)(j)(kTilde(i, j)))
      val corr_tau = distinct1D(i, j)
        .map(k => masks.tau(i)(j)(k) ^ masks.tauPrime(i)(k)(j))
        .reduceBalancedTree(_ ^ _)
      val corr_epsilon = distinct1D(i, j)
        .map(k => masks.epsilon(i)(j)(k) ^ masks.epsilonPrime(i)(k)(j))
        .reduceBalancedTree(_ ^ _)

      partial_inner_theta_corr(i)(j) := corr_two_dom_b ^ corr_two_dom_c ^ corr_tau ^ corr_epsilon
    }
    {
      val corr_two_dom_b = g.mul(io.b(i), masks.sigmaPrime(i)(kTilde(i, j))(j))
      val corr_two_dom_c = g.mul(io.c(i), masks.betaPrime(i)(j)(kTilde(i, j)))
      val corr_tau = distinct1D(i, j)
        .map(k => masks.tau2Prime(i)(j)(k))
        .reduceBalancedTree(_ ^ _)
      val corr_epsilon = distinct1D(i, j)
        .map(k => masks.epsilon2Prime(i)(j)(k))
        .reduceBalancedTree(_ ^ _)

      partial_inner_thetaPrime_corr(i)(j) := corr_two_dom_b ^ corr_two_dom_c ^ corr_tau ^ corr_epsilon
    }
    {
      val corr_two_dom_b = g.mul(io.b(i), masks.sigmaHat(i)(kTilde(i, j))(j))
      val corr_two_dom_c = g.mul(io.c(i), masks.betaHat(i)(j)(kTilde(i, j)))
      partial_inner_theta2Prime_corr(i)(j) := corr_two_dom_b ^ corr_two_dom_c
    }
    {
      val corr_two_dom_b = g.mul(io.b(i), masks.sigmaPrimeHat(i)(kTilde(i, j))(j))
      val corr_two_dom_c = g.mul(io.c(i), masks.betaPrimeHat(i)(j)(kTilde(i, j)))
      partial_inner_theta3Prime_corr(i)(j) := corr_two_dom_b ^ corr_two_dom_c
    }
  }
  for (n <- 0 until g.numZ) {
    for (i <- 0 until g.numShares) {
      val theta_corr = distinct1D(i)
        .map(j => RegNext(g.mul(io.a(n)(i), partial_inner_theta_corr(i)(j)) ^ masks.theta(n)(i)(j)))
        .reduceBalancedTree(_ ^ _)
      val thetaPrime_corr = distinct1D(i)
        .map(j => RegNext(g.mul(io.a(n)(i), partial_inner_thetaPrime_corr(i)(j)) ^ masks.thetaPrime(n)(i)(j)))
        .reduceBalancedTree(_ ^ _)
      val theta2Prime_corr = distinct1D(i)
        .map(j => RegNext(g.mul(io.a(n)(i), partial_inner_theta2Prime_corr(i)(j)) ^ masks.theta2Prime(n)(i)(j)))
        .reduceBalancedTree(_ ^ _)
      val theta3Prime_corr = distinct1D(i)
        .map(j => RegNext(g.mul(io.a(n)(i), partial_inner_theta3Prime_corr(i)(j)) ^ masks.theta3Prime(n)(i)(j)))
        .reduceBalancedTree(_ ^ _)
      io.z(n)(i) := g.mul(
        pipelined.a(n)(i),
        partial_z(i) ^ partial_corr(i)
      ) ^ theta_corr ^ thetaPrime_corr ^ theta2Prime_corr ^ theta3Prime_corr
    }
  }

  g.hasYPort generate {
    val y0_corr = distinct1D(0)
      .map(j =>
        RegNext(partial_inner_theta_corr(0)(j) ^ masks.kappa(j))
          ^ RegNext(partial_inner_thetaPrime_corr(0)(j) ^ masks.kappaPrime(j))
          ^ RegNext(partial_inner_theta2Prime_corr(0)(j) ^ masks.kappa2Prime(j))
          ^ RegNext(partial_inner_theta3Prime_corr(0)(j) ^ masks.kappa3Prime(j))
      )
      .reduceBalancedTree(_ ^ _)
    io.y(0) := partial_z(0) ^ partial_corr(0) ^ y0_corr
    io.y(1 until g.numShares) := RegNext(
      masks.kappa(1 until g.numShares)
        ^ masks.kappaPrime(1 until g.numShares)
        ^ masks.kappa2Prime(1 until g.numShares)
        ^ masks.kappa3Prime(1 until g.numShares)
    )
  }
}
