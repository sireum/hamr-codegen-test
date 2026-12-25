// Milestone 3 fixture (3a'): the temperature controller's C++ fixture checked through the test API -- the correct
// behavior and each deliberate fault's observable effect (fixture_control.hpp), until the property tests (3e, 3f)
// check the contracts themselves. One binary: tcp_tempControl_TEST_LIBRARIES links the sensor's and the operator
// interface's libraries.
#include <gtest/gtest.h>

#include <algorithm>
#include <string>
#include <vector>

#include "temp_control_cpp_pkg/test/tcp_tempControl_test_api.hpp"
#include "temp_control_cpp_pkg/test/tcp_tempSensor_test_api.hpp"
#include "temp_control_cpp_pkg/test/tcp_opInterface_test_api.hpp"
#include "fixture_control.hpp"

// 3d: the generated ROS adapters of the C GUMBOX (header-only)
#include "temp_control_cpp_pkg/gumbox/hamr_gumbox_ros_adapters.hpp"
// 3e: the generated harness of the temperature controller (links temp_control_cpp_pkg_gumbox: suite.properties)
#include "temp_control_cpp_pkg/test/tcp_tempControl_gumbox_harness.hpp"
// 3f: the properties under the suite's profile (links rapidcheck: suite.properties)
#include "tcp_tempControl_gumbox_profiles.hpp"

using FanCmd = temp_control_cpp_pkg_interfaces::msg::FanCmd;
using FanAck = temp_control_cpp_pkg_interfaces::msg::FanAck;
using Temperature = temp_control_cpp_pkg_interfaces::msg::Temperature;
using SetPoint = temp_control_cpp_pkg_interfaces::msg::SetPoint;
using fixture::Fault;

static Temperature degreesF(float d) {
    Temperature t;
    t.degrees.data = d;
    return t;
}

static SetPoint setPoint(float low, float high) {
    SetPoint sp;
    sp.low = degreesF(low);
    sp.high = degreesF(high);
    return sp;
}

static FanCmd fan(uint8_t c) {
    FanCmd f;
    f.fan_cmd = c;
    return f;
}

class TempControlFixture : public ::testing::Test {
protected:
    void SetUp() override {
        fixture::fault = Fault::None;
        fixture::sensorStep = 0;
    }
    void TearDown() override {
        fixture::fault = Fault::None;
    }
    // a reading with its event: the tempChanged dispatch
    hamr::TestResult reading(tcp_tempControl_test_access &t, float d) {
        t.put_currentTemp(degreesF(d));
        return t.call_tempChanged();
    }
    hamr::TestContext ctx;
};

//=================================================
//  t e m p C o n t r o l, correct
//=================================================
TEST_F(TempControlFixture, InitializeSetsTheState) {
    tcp_tempControl_test_access t(ctx.get());
    EXPECT_EQ(t.get_currentSetPoint().low.degrees.data, 70.0f);
    EXPECT_EQ(t.get_currentSetPoint().high.degrees.data, 80.0f);
    EXPECT_EQ(t.get_currentFanState().fan_cmd, FanCmd::FAN_CMD_OFF);
    EXPECT_EQ(t.get_latestTemp().degrees.data, 72.0f);
    EXPECT_TRUE(t.captured_fanCmd().empty());
}

TEST_F(TempControlFixture, TheControlLaw) {
    tcp_tempControl_test_access t(ctx.get());
    ASSERT_TRUE(reading(t, 75.0f).ok());  // within the set point: unchanged, nothing sent
    EXPECT_EQ(t.get_currentFanState().fan_cmd, FanCmd::FAN_CMD_OFF);
    EXPECT_TRUE(t.captured_fanCmd().empty());
    ASSERT_TRUE(reading(t, 85.0f).ok());  // above: On, sent
    EXPECT_EQ(t.get_latestTemp().degrees.data, 85.0f);
    EXPECT_EQ(t.get_currentFanState().fan_cmd, FanCmd::FAN_CMD_ON);
    ASSERT_EQ(t.captured_fanCmd().size(), 1u);
    EXPECT_EQ(t.captured_fanCmd()[0].fan_cmd, FanCmd::FAN_CMD_ON);
    ASSERT_TRUE(reading(t, 70.0f).ok());  // at the low bound: within, unchanged
    EXPECT_EQ(t.get_currentFanState().fan_cmd, FanCmd::FAN_CMD_ON);
    EXPECT_TRUE(t.captured_fanCmd().empty());
    ASSERT_TRUE(reading(t, 65.0f).ok());  // below: Off, sent
    EXPECT_EQ(t.get_currentFanState().fan_cmd, FanCmd::FAN_CMD_OFF);
    ASSERT_EQ(t.captured_fanCmd().size(), 1u);
}

TEST_F(TempControlFixture, ASetPointIsStoredAndReevaluated) {
    tcp_tempControl_test_access t(ctx.get());
    ASSERT_TRUE(t.call_setPoint(setPoint(60.0f, 65.0f)).ok());  // latest 72 is now above the high bound
    EXPECT_EQ(t.get_currentSetPoint().high.degrees.data, 65.0f);
    EXPECT_EQ(t.get_latestTemp().degrees.data, 72.0f);
    EXPECT_EQ(t.get_currentFanState().fan_cmd, FanCmd::FAN_CMD_ON);
    ASSERT_EQ(t.captured_fanCmd().size(), 1u);
}

TEST_F(TempControlFixture, AnAcknowledgementSendsNothing) {
    tcp_tempControl_test_access t(ctx.get());
    FanAck ack;
    ack.fan_ack = FanAck::FAN_ACK_OK;
    ASSERT_TRUE(t.call_fanAck(ack).ok());
    EXPECT_TRUE(t.captured_fanCmd().empty());
    EXPECT_EQ(t.get_currentFanState().fan_cmd, FanCmd::FAN_CMD_OFF);
}

//=================================================
//  t e m p C o n t r o l, each fault
//=================================================
TEST_F(TempControlFixture, FaultBoundary) {
    fixture::fault = Fault::Boundary;
    tcp_tempControl_test_access t(ctx.get());
    t.put_currentFanState(fan(FanCmd::FAN_CMD_ON));
    ASSERT_TRUE(reading(t, 70.0f).ok());  // latest == low: TC_Req_03 keeps On; the fault turns it Off
    EXPECT_EQ(t.get_currentFanState().fan_cmd, FanCmd::FAN_CMD_OFF);
}

TEST_F(TempControlFixture, FaultMissedStateUpdate) {
    fixture::fault = Fault::MissedStateUpdate;
    tcp_tempControl_test_access t(ctx.get());
    ASSERT_TRUE(t.call_setPoint(setPoint(60.0f, 65.0f)).ok());
    EXPECT_EQ(t.get_currentSetPoint().high.degrees.data, 80.0f);  // not stored
}

TEST_F(TempControlFixture, FaultWrongOutput) {
    fixture::fault = Fault::WrongOutput;
    tcp_tempControl_test_access t(ctx.get());
    ASSERT_TRUE(reading(t, 85.0f).ok());
    EXPECT_EQ(t.get_currentFanState().fan_cmd, FanCmd::FAN_CMD_ON);
    ASSERT_EQ(t.captured_fanCmd().size(), 1u);
    EXPECT_EQ(t.captured_fanCmd()[0].fan_cmd, FanCmd::FAN_CMD_OFF);  // the previous state sent
}

TEST_F(TempControlFixture, FaultNoSendBroken) {
    fixture::fault = Fault::NoSendBroken;
    tcp_tempControl_test_access t(ctx.get());
    FanAck ack;
    ack.fan_ack = FanAck::FAN_ACK_OK;
    ASSERT_TRUE(t.call_fanAck(ack).ok());
    EXPECT_EQ(t.captured_fanCmd().size(), 1u);  // noEventsSent broken
}

TEST_F(TempControlFixture, FaultGeneralBroken) {
    fixture::fault = Fault::GeneralBroken;
    tcp_tempControl_test_access t(ctx.get());
    ASSERT_TRUE(t.call_setPoint(setPoint(60.0f, 65.0f)).ok());
    EXPECT_EQ(t.get_currentSetPoint().high.degrees.data, 65.0f);  // stored (setPointChanged holds)
    EXPECT_EQ(t.get_currentFanState().fan_cmd, FanCmd::FAN_CMD_OFF);  // but 72 > 65 and the fan stays Off
    EXPECT_TRUE(t.captured_fanCmd().empty());
}

TEST_F(TempControlFixture, FaultTwoFaults) {
    fixture::fault = Fault::TwoFaults;
    tcp_tempControl_test_access t(ctx.get());
    ASSERT_TRUE(t.call_setPoint(setPoint(60.0f, 65.0f)).ok());
    EXPECT_EQ(t.get_currentSetPoint().high.degrees.data, 80.0f);  // MissedStateUpdate
    t.put_currentFanState(fan(FanCmd::FAN_CMD_ON));
    ASSERT_TRUE(reading(t, 70.0f).ok());
    EXPECT_EQ(t.get_currentFanState().fan_cmd, FanCmd::FAN_CMD_OFF);  // Boundary
}

//=================================================
//  t e m p S e n s o r  and  o p I n t e r f a c e
//=================================================
TEST_F(TempControlFixture, TheSensor) {
    tcp_tempSensor_test_access s(ctx.get());
    ASSERT_EQ(s.captured_currentTemp().size(), 1u);  // initialize's reading, released
    EXPECT_EQ(s.captured_currentTemp()[0].degrees.data, 72.0f);
    for (float expected : {75.0f, 90.0f, 60.0f}) {
        ASSERT_TRUE(s.call_timeTriggered().ok());
        ASSERT_EQ(s.captured_currentTemp().size(), 1u);
        EXPECT_EQ(s.captured_currentTemp()[0].degrees.data, expected);
        EXPECT_EQ(s.captured_tempChanged().size(), 1u);
    }
}

TEST_F(TempControlFixture, FaultSensorInitAndRange) {
    fixture::fault = Fault::SensorInit;
    {
        tcp_tempSensor_test_access s(ctx.get());
        ASSERT_EQ(s.captured_currentTemp().size(), 1u);
        EXPECT_EQ(s.captured_currentTemp()[0].degrees.data, 73.0f);
    }
    fixture::fault = Fault::SensorRange;
    tcp_tempSensor_test_access s(ctx.get());
    ASSERT_TRUE(s.call_timeTriggered().ok());
    ASSERT_EQ(s.captured_currentTemp().size(), 1u);
    EXPECT_EQ(s.captured_currentTemp()[0].degrees.data, 130.0f);
}

TEST_F(TempControlFixture, TheOperatorInterface) {
    tcp_opInterface_test_access o(ctx.get());
    ASSERT_EQ(o.captured_setPoint().size(), 1u);
    EXPECT_EQ(o.captured_setPoint()[0].low.degrees.data, 70.0f);
    fixture::fault = Fault::OpInvalidSetPoint;
    ASSERT_TRUE(o.call_timeTriggered().ok());
    ASSERT_EQ(o.captured_setPoint().size(), 1u);
    EXPECT_EQ(o.captured_setPoint()[0].low.degrees.data, 40.0f);  // below the invariant's 50
}

// ---------------------------------------------------------------------------------------------------------------------
// 3d: the ROS adapters against independently written expected values (both directions) and the enum rejections

namespace ra = hamr::gumbox::ros;

TEST(Adapters, SetPointBothWays) {
    SetPoint m;
    m.low.degrees.data = 55.5f; m.low.unit.temp_unit = 2;      // Kelvin
    m.high.degrees.data = 80.25f; m.high.unit.temp_unit = 1;   // Celsius
    hamr_TempControl_SetPoint p;
    ra::AdapterError e;
    ASSERT_TRUE(ra::from_ros(m, &p, &e)) << e.path << ": " << e.reason;
    EXPECT_EQ(p.low.degrees, 55.5f); EXPECT_EQ(p.low.unit, static_cast<hamr_TempControl_TempUnit>(hamr_TempControl_TempUnit_Kelvin));
    EXPECT_EQ(p.high.degrees, 80.25f); EXPECT_EQ(p.high.unit, static_cast<hamr_TempControl_TempUnit>(hamr_TempControl_TempUnit_Celsius));

    hamr_TempControl_SetPoint q = {{-40.0f, hamr_TempControl_TempUnit_Fahrenheit}, {100.0f, hamr_TempControl_TempUnit_Celsius}};
    SetPoint n;
    ASSERT_TRUE(ra::to_ros(q, &n, &e));
    EXPECT_EQ(n.low.degrees.data, -40.0f); EXPECT_EQ(n.low.unit.temp_unit, temp_control_cpp_pkg_interfaces::msg::TempUnit::TEMP_UNIT_FAHRENHEIT);
    EXPECT_EQ(n.high.degrees.data, 100.0f); EXPECT_EQ(n.high.unit.temp_unit, temp_control_cpp_pkg_interfaces::msg::TempUnit::TEMP_UNIT_CELSIUS);
}

TEST(Adapters, EnumsBothWaysAndOutOfRange) {
    FanCmd c;
    c.fan_cmd = FanCmd::FAN_CMD_OFF;
    hamr_TempControl_FanCmd v = 7;
    ra::AdapterError e;
    ASSERT_TRUE(ra::from_ros(c, &v, &e));
    EXPECT_EQ(v, static_cast<hamr_TempControl_FanCmd>(hamr_TempControl_FanCmd_Off));
    FanAck a;
    ASSERT_TRUE(ra::to_ros(static_cast<hamr_TempControl_FanAck>(hamr_TempControl_FanAck_Error), &a, &e));
    EXPECT_EQ(a.fan_ack, FanAck::FAN_ACK_ERROR);

    SetPoint m;
    m.high.unit.temp_unit = 3;
    hamr_TempControl_SetPoint p;
    EXPECT_FALSE(ra::from_ros(m, &p, &e));
    EXPECT_EQ(e.path, ".high.unit");
    EXPECT_EQ(e.reason, "the value 3 is outside the 3 literals of TempControl::TempUnit");
    ra::AdapterError e2;
    EXPECT_FALSE(ra::to_ros(hamr_TempControl_FanCmd(2), &c, &e2));
    EXPECT_EQ(e2.path, "");
    EXPECT_EQ(e2.reason, "the value 2 is outside the 2 literals of TempControl::FanCmd");
}

// ---------------------------------------------------------------------------------------------------------------------
// 3e: the harness on hand-picked vectors of the sporadic controller: state installed (PS), each trigger, MustSend and
// NoSend, a general guarantee, a handler guarantee

namespace tc = tcp_tempControl_gumbox;
using hamr::gumbox::harness::Kind;
using hamr::gumbox::harness::Phase;

static hamr_TempControl_Temperature degF(float d) {
    return hamr_TempControl_Temperature{d, hamr_TempControl_TempUnit_Fahrenheit};
}

// the initialized state: set point 70..80, latest 72, fan Off; the current temperature as given
static tc::PreState state0(float current, uint32_t fan) {
    tc::PreState p{};
    p.In_currentFanState = fan;
    p.In_currentSetPoint = hamr_TempControl_SetPoint{degF(70.0f), degF(80.0f)};
    p.In_latestTemp = degF(72.0f);
    p.api_currentTemp = degF(current);
    return p;
}

class ControllerHarness : public ::testing::Test {
protected:
    void SetUp() override { fixture::fault = Fault::None; }
    void TearDown() override { fixture::fault = Fault::None; }
    tc::Harness h;
};

TEST_F(ControllerHarness, InitializeHolds) {
    const tc::Trial t = h.testInitialize();
    EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Pass) << t.outcome.describe();
    EXPECT_EQ(t.post.post_latestTemp.degrees, 72.0f);
    EXPECT_FALSE(t.post.api_fanCmd_present);
}

TEST_F(ControllerHarness, AHotReadingTurnsTheFanOnAndSendsIt) {
    tc::PreState p = state0(85.0f, hamr_TempControl_FanCmd_Off);
    p.api_tempChanged_present = true;
    const tc::Trial t = h.testComputePS(tc::Trigger::tempChanged, p);
    ASSERT_EQ(t.outcome.kind, Kind::Post_Condition_Pass) << t.outcome.describe();
    EXPECT_EQ(t.post.post_currentFanState, static_cast<uint32_t>(hamr_TempControl_FanCmd_On));
    ASSERT_TRUE(t.post.api_fanCmd_present);
    EXPECT_EQ(t.post.api_fanCmd, static_cast<uint32_t>(hamr_TempControl_FanCmd_On));
    EXPECT_EQ(t.post.post_latestTemp.degrees, 85.0f);
}

TEST_F(ControllerHarness, TheBoundaryFaultBreaksTheInRangeLaw) {
    fixture::fault = Fault::Boundary;              // at latest == low the fan is forced Off although it was On
    tc::PreState p = state0(70.0f, hamr_TempControl_FanCmd_On);
    p.api_tempChanged_present = true;
    const tc::Trial t = h.testComputePS(tc::Trigger::tempChanged, p);
    EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Fail) << t.outcome.describe();
    EXPECT_EQ(t.outcome.clauseKind, "compute guarantee");
    EXPECT_EQ(t.outcome.clauseId, "TC_Req_03");
}

TEST_F(ControllerHarness, HandlerFaults) {
    fixture::fault = Fault::NoSendBroken;          // an acknowledgement sends a fan command
    tc::PreState a = state0(72.0f, hamr_TempControl_FanCmd_Off);
    a.api_fanAck_present = true;
    a.api_fanAck = hamr_TempControl_FanAck_Ok;
    tc::Trial t = h.testComputePS(tc::Trigger::fanAck, a);
    EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Fail) << t.outcome.describe();
    // the general mustSendFanCmd (an unchanged fan state: NoSend) comes before the handler's noEventsSent
    EXPECT_EQ(t.outcome.clauseKind, "compute guarantee");
    EXPECT_EQ(t.outcome.clauseId, "mustSendFanCmd");

    fixture::fault = Fault::MissedStateUpdate;     // a new set point is not stored
    tc::PreState s = state0(72.0f, hamr_TempControl_FanCmd_Off);
    s.api_setPoint_present = true;
    s.api_setPoint = hamr_TempControl_SetPoint{degF(60.0f), degF(75.0f)};
    t = h.testComputePS(tc::Trigger::setPoint, s);
    EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Fail) << t.outcome.describe();
    EXPECT_EQ(t.outcome.clauseId, "setPointChanged");
}

TEST_F(ControllerHarness, TheStateAssumesDiscard) {
    // a1: a latest temperature below the set point with the fan On contradicts the state invariant the handlers keep
    tc::PreState p = state0(72.0f, hamr_TempControl_FanCmd_On);
    p.In_latestTemp = degF(60.0f);
    p.api_tempChanged_present = true;
    const tc::Trial t = h.testComputePS(tc::Trigger::tempChanged, p);
    EXPECT_EQ(t.outcome.kind, Kind::Pre_Condition_Unsat) << t.outcome.describe();
    EXPECT_EQ(t.outcome.clauseId, "a1");
}

// ---------------------------------------------------------------------------------------------------------------------
// 3f: the controller's properties under the suite's profile: each holds on the correct controller, each fault is found
// with its clause (the boundary fault too: the profile draws readings on the set points' grid)

static tc::Configuration controllerConfig() {
    return tc::Configuration::of<tcp_tempControl_gumbox_profiles::Profile>("default", "Profile");
}

TEST_F(ControllerHarness, EveryPropertyHoldsOnTheCorrectController) {
    for (tc::Trigger t : tc::triggers()) {
        const tc::PropertyReport r = tc::runProperty(controllerConfig(), t);
        EXPECT_EQ(r.rc.kind, hamr::rc_compat::Kind::Success) << r.describe();
    }
}

TEST_F(ControllerHarness, PropertiesFindEachFault) {
    struct Case { Fault f; tc::Trigger trigger; std::vector<std::string> ids; };
    const std::vector<Case> cases = {
        {Fault::Boundary, tc::Trigger::tempChanged, {"TC_Req_03"}},
        {Fault::MissedStateUpdate, tc::Trigger::setPoint, {"setPointChanged"}},
        {Fault::WrongOutput, tc::Trigger::tempChanged, {"mustSendFanCmd"}},
        {Fault::NoSendBroken, tc::Trigger::fanAck, {"mustSendFanCmd"}},   // the general guarantee before noEventsSent
        {Fault::GeneralBroken, tc::Trigger::setPoint, {"TC_Req_01", "TC_Req_02", "TC_Req_03", "mustSendFanCmd"}},
    };
    for (const Case &k : cases) {
        fixture::fault = k.f;
        const tc::PropertyReport r = tc::runProperty(controllerConfig(), k.trigger);
        ASSERT_TRUE(r.hasFailure) << k.ids[0] << ": " << r.describe();
        EXPECT_NE(std::find(k.ids.begin(), k.ids.end(), r.failure.outcome.clauseId), k.ids.end()) << r.describe();
        EXPECT_EQ(r.failure.outcome.identity(), r.identity);
    }
}
