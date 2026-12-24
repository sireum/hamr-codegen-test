// Milestone 3 fixture (3a'): the temperature controller's C++ fixture checked through the test API -- the correct
// behavior and each deliberate fault's observable effect (fixture_control.hpp), until the property tests (3e, 3f)
// check the contracts themselves. One binary: tcp_tempControl_TEST_LIBRARIES links the sensor's and the operator
// interface's libraries.
#include <gtest/gtest.h>

#include "temp_control_cpp_pkg/test/tcp_tempControl_test_api.hpp"
#include "temp_control_cpp_pkg/test/tcp_tempSensor_test_api.hpp"
#include "temp_control_cpp_pkg/test/tcp_opInterface_test_api.hpp"
#include "fixture_control.hpp"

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
