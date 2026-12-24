// Milestone 3 fixture (3a'): the Simple Isolette's C++ fixture checked through the test API -- the correct
// behavior and each deliberate fault's observable effect (fixture_control.hpp), until the property tests (3e, 3f)
// check the contracts themselves. One binary: thermostat_thermostat_TEST_LIBRARIES links the sensor's library.
#include <gtest/gtest.h>

#include "isolette_cpp_pkg/test/thermostat_thermostat_test_api.hpp"
#include "isolette_cpp_pkg/test/temp_sensor_temp_sensor_test_api.hpp"
#include "fixture_control.hpp"

// 3d: the generated ROS adapters of the C GUMBOX (header-only)
#include "isolette_cpp_pkg/gumbox/hamr_gumbox_ros_adapters.hpp"

using OnOff = isolette_cpp_pkg_interfaces::msg::OnOff;
using Temp = isolette_cpp_pkg_interfaces::msg::Temp;
using SetPoints = isolette_cpp_pkg_interfaces::msg::SetPoints;
using fixture::Fault;

static Temp temp(int32_t d) {
    Temp t;
    t.degrees.data = d;
    return t;
}

static SetPoints desired(int32_t lower, int32_t upper) {
    SetPoints sp;
    sp.lower = temp(lower);
    sp.upper = temp(upper);
    return sp;
}

static OnOff onOff(uint8_t v) {
    OnOff o;
    o.on_off = v;
    return o;
}

class IsoletteFixture : public ::testing::Test {
protected:
    void SetUp() override {
        fixture::fault = Fault::None;
    }
    void TearDown() override {
        fixture::fault = Fault::None;
    }
    // one period with the given inputs
    hamr::TestResult period(thermostat_thermostat_test_access &t, int32_t current, int32_t lower, int32_t upper) {
        t.put_current_temp(temp(current));
        t.put_desired_temp(desired(lower, upper));
        return t.call_timeTriggered();
    }
    uint8_t heat(thermostat_thermostat_test_access &t) {
        return t.captured_heat_control().empty() ? 255 : t.captured_heat_control().back().on_off;
    }
    hamr::TestContext ctx;
};

//=================================================
//  t h e r m o s t a t, correct
//=================================================
TEST_F(IsoletteFixture, InitializeTurnsTheHeatOff) {
    thermostat_thermostat_test_access t(ctx.get());
    EXPECT_EQ(t.get_lastCmd().on_off, OnOff::ON_OFF_OFF);
    EXPECT_EQ(heat(t), OnOff::ON_OFF_OFF);
    ASSERT_EQ(t.captured_display_temp().size(), 1u);
}

TEST_F(IsoletteFixture, TheCases) {
    thermostat_thermostat_test_access t(ctx.get());
    ASSERT_TRUE(period(t, 96, 97, 100).ok());  // REQ_THERM_2: below, On
    EXPECT_EQ(heat(t), OnOff::ON_OFF_ONN);
    EXPECT_EQ(t.get_lastCmd().on_off, OnOff::ON_OFF_ONN);
    ASSERT_EQ(t.captured_display_temp().size(), 1u);
    EXPECT_EQ(t.captured_display_temp()[0].degrees.data, 96);  // REQ_THERM_7
    ASSERT_TRUE(period(t, 97, 97, 100).ok());  // REQ_THERM_4: in band (at the lower bound), unchanged
    EXPECT_EQ(heat(t), OnOff::ON_OFF_ONN);
    ASSERT_TRUE(period(t, 101, 97, 100).ok());  // REQ_THERM_3: above, Off
    EXPECT_EQ(heat(t), OnOff::ON_OFF_OFF);
    EXPECT_EQ(t.get_lastCmd().on_off, OnOff::ON_OFF_OFF);
}

TEST_F(IsoletteFixture, TheInstalledStateDecidesInTheBand) {
    thermostat_thermostat_test_access t(ctx.get());
    t.put_lastCmd(onOff(OnOff::ON_OFF_ONN));  // the PS form's In_lastCmd = Onn
    ASSERT_TRUE(period(t, 98, 97, 100).ok());
    EXPECT_EQ(heat(t), OnOff::ON_OFF_ONN);
}

//=================================================
//  t h e r m o s t a t, each fault
//=================================================
TEST_F(IsoletteFixture, FaultBoundary) {
    fixture::fault = Fault::Boundary;
    thermostat_thermostat_test_access t(ctx.get());
    ASSERT_TRUE(period(t, 97, 97, 100).ok());  // in band, lastCmd Off: the fault turns the heat On
    EXPECT_EQ(heat(t), OnOff::ON_OFF_ONN);
}

TEST_F(IsoletteFixture, FaultMissedStateUpdate) {
    fixture::fault = Fault::MissedStateUpdate;
    thermostat_thermostat_test_access t(ctx.get());
    ASSERT_TRUE(period(t, 96, 97, 100).ok());
    EXPECT_EQ(heat(t), OnOff::ON_OFF_ONN);
    EXPECT_EQ(t.get_lastCmd().on_off, OnOff::ON_OFF_OFF);  // lastCmd != heat_control
}

TEST_F(IsoletteFixture, FaultWrongOutput) {
    fixture::fault = Fault::WrongOutput;
    thermostat_thermostat_test_access t(ctx.get());
    ASSERT_TRUE(period(t, 98, 97, 100).ok());
    ASSERT_EQ(t.captured_display_temp().size(), 1u);
    EXPECT_EQ(t.captured_display_temp()[0].degrees.data, 97);  // the lower set point, not the current 98
}

TEST_F(IsoletteFixture, FaultInitOn) {
    fixture::fault = Fault::InitOn;
    thermostat_thermostat_test_access t(ctx.get());
    EXPECT_EQ(heat(t), OnOff::ON_OFF_ONN);
}

TEST_F(IsoletteFixture, FaultTwoFaults) {
    fixture::fault = Fault::TwoFaults;
    thermostat_thermostat_test_access t(ctx.get());
    ASSERT_TRUE(period(t, 97, 97, 100).ok());
    EXPECT_EQ(heat(t), OnOff::ON_OFF_ONN);                  // Boundary
    EXPECT_EQ(t.get_lastCmd().on_off, OnOff::ON_OFF_OFF);  // MissedStateUpdate
}

//=================================================
//  t e m p _ s e n s o r
//=================================================
TEST_F(IsoletteFixture, TheSensorAndItsFault) {
    {
        temp_sensor_temp_sensor_test_access s(ctx.get());
        ASSERT_TRUE(s.call_timeTriggered().ok());
        ASSERT_EQ(s.captured_current_temp().size(), 1u);
        EXPECT_EQ(s.captured_current_temp()[0].degrees.data, 98);
    }
    fixture::fault = Fault::SensorRange;
    temp_sensor_temp_sensor_test_access s(ctx.get());
    ASSERT_TRUE(s.call_timeTriggered().ok());
    ASSERT_EQ(s.captured_current_temp().size(), 1u);
    EXPECT_EQ(s.captured_current_temp()[0].degrees.data, 104);
}

// ---------------------------------------------------------------------------------------------------------------------
// 3d: the ROS adapters against independently written expected values (both directions) and the enum rejection

namespace ra = hamr::gumbox::ros;

TEST(Adapters, SetPointsBothWays) {
    SetPoints m;
    m.lower.degrees.data = 97; m.upper.degrees.data = 100;
    hamr_Isolette_Data_Model_Set_Points p;
    ra::AdapterError e;
    ASSERT_TRUE(ra::from_ros(m, &p, &e));
    EXPECT_EQ(p.lower.degrees, 97); EXPECT_EQ(p.upper.degrees, 100);
    hamr_Isolette_Data_Model_Set_Points q = {{-5}, {2147483647}};
    SetPoints n;
    ASSERT_TRUE(ra::to_ros(q, &n, &e));
    EXPECT_EQ(n.lower.degrees.data, -5); EXPECT_EQ(n.upper.degrees.data, 2147483647);
}

TEST(Adapters, OnOffBothWaysAndOutOfRange) {
    OnOff m;
    m.on_off = OnOff::ON_OFF_OFF;
    hamr_Isolette_Data_Model_On_Off v = 0;
    ra::AdapterError e;
    ASSERT_TRUE(ra::from_ros(m, &v, &e));
    EXPECT_EQ(v, static_cast<hamr_Isolette_Data_Model_On_Off>(hamr_Isolette_Data_Model_On_Off_Off));
    ASSERT_TRUE(ra::to_ros(static_cast<hamr_Isolette_Data_Model_On_Off>(hamr_Isolette_Data_Model_On_Off_Onn), &m, &e));
    EXPECT_EQ(m.on_off, OnOff::ON_OFF_ONN);
    m.on_off = 2;
    EXPECT_FALSE(ra::from_ros(m, &v, &e));
    EXPECT_EQ(e.reason, "the value 2 is outside the 2 literals of Isolette_Data_Model::On_Off");
}
