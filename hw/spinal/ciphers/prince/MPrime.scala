package ciphers.prince

import spinal.core._

import scala.language.postfixOps

case class MPrime() extends Component {
  var io = new Bundle {
    val state = in(Bits(64 bits))
    val next = out(Bits(64 bits))
  }

  io.next := B(
    io.state(59) ^ io.state(55) ^ io.state(51),
    io.state(62) ^ io.state(54) ^ io.state(50),
    io.state(61) ^ io.state(57) ^ io.state(49),
    io.state(60) ^ io.state(56) ^ io.state(52),
    io.state(63) ^ io.state(59) ^ io.state(55),
    io.state(58) ^ io.state(54) ^ io.state(50),
    io.state(61) ^ io.state(53) ^ io.state(49),
    io.state(60) ^ io.state(56) ^ io.state(48),
    io.state(63) ^ io.state(59) ^ io.state(51),
    io.state(62) ^ io.state(58) ^ io.state(54),
    io.state(57) ^ io.state(53) ^ io.state(49),
    io.state(60) ^ io.state(52) ^ io.state(48),
    io.state(63) ^ io.state(55) ^ io.state(51),
    io.state(62) ^ io.state(58) ^ io.state(50),
    io.state(61) ^ io.state(57) ^ io.state(53),
    io.state(56) ^ io.state(52) ^ io.state(48),
    io.state(47) ^ io.state(43) ^ io.state(39),
    io.state(42) ^ io.state(38) ^ io.state(34),
    io.state(45) ^ io.state(37) ^ io.state(33),
    io.state(44) ^ io.state(40) ^ io.state(32),
    io.state(47) ^ io.state(43) ^ io.state(35),
    io.state(46) ^ io.state(42) ^ io.state(38),
    io.state(41) ^ io.state(37) ^ io.state(33),
    io.state(44) ^ io.state(36) ^ io.state(32),
    io.state(47) ^ io.state(39) ^ io.state(35),
    io.state(46) ^ io.state(42) ^ io.state(34),
    io.state(45) ^ io.state(41) ^ io.state(37),
    io.state(40) ^ io.state(36) ^ io.state(32),
    io.state(43) ^ io.state(39) ^ io.state(35),
    io.state(46) ^ io.state(38) ^ io.state(34),
    io.state(45) ^ io.state(41) ^ io.state(33),
    io.state(44) ^ io.state(40) ^ io.state(36),
    io.state(31) ^ io.state(27) ^ io.state(23),
    io.state(26) ^ io.state(22) ^ io.state(18),
    io.state(29) ^ io.state(21) ^ io.state(17),
    io.state(28) ^ io.state(24) ^ io.state(16),
    io.state(31) ^ io.state(27) ^ io.state(19),
    io.state(30) ^ io.state(26) ^ io.state(22),
    io.state(25) ^ io.state(21) ^ io.state(17),
    io.state(28) ^ io.state(20) ^ io.state(16),
    io.state(31) ^ io.state(23) ^ io.state(19),
    io.state(30) ^ io.state(26) ^ io.state(18),
    io.state(29) ^ io.state(25) ^ io.state(21),
    io.state(24) ^ io.state(20) ^ io.state(16),
    io.state(27) ^ io.state(23) ^ io.state(19),
    io.state(30) ^ io.state(22) ^ io.state(18),
    io.state(29) ^ io.state(25) ^ io.state(17),
    io.state(28) ^ io.state(24) ^ io.state(20),
    io.state(11) ^ io.state(7) ^ io.state(3),
    io.state(14) ^ io.state(6) ^ io.state(2),
    io.state(13) ^ io.state(9) ^ io.state(1),
    io.state(12) ^ io.state(8) ^ io.state(4),
    io.state(15) ^ io.state(11) ^ io.state(7),
    io.state(10) ^ io.state(6) ^ io.state(2),
    io.state(13) ^ io.state(5) ^ io.state(1),
    io.state(12) ^ io.state(8) ^ io.state(0),
    io.state(15) ^ io.state(11) ^ io.state(3),
    io.state(14) ^ io.state(10) ^ io.state(6),
    io.state(9) ^ io.state(5) ^ io.state(1),
    io.state(12) ^ io.state(4) ^ io.state(0),
    io.state(15) ^ io.state(7) ^ io.state(3),
    io.state(14) ^ io.state(10) ^ io.state(2),
    io.state(13) ^ io.state(9) ^ io.state(5),
    io.state(8) ^ io.state(4) ^ io.state(0)
  )

}
