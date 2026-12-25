// Milestone 3 fixture (3a'): the Simple Isolette's C++ fixture checked through the test API -- the correct
// behavior and each deliberate fault's observable effect (fixture_control.hpp), until the property tests (3e, 3f)
// check the contracts themselves. One binary: thermostat_thermostat_TEST_LIBRARIES links the sensor's library.
#include <gtest/gtest.h>

#include <cstdint>
#include <iostream>

#include "isolette_cpp_pkg/test/thermostat_thermostat_test_api.hpp"
#include "isolette_cpp_pkg/test/temp_sensor_temp_sensor_test_api.hpp"
#include "fixture_control.hpp"

// 3d: the generated ROS adapters of the C GUMBOX (header-only)
#include "isolette_cpp_pkg/gumbox/hamr_gumbox_ros_adapters.hpp"
// 3e: the generated harness of the thermostat (links isolette_cpp_pkg_gumbox: suite.properties)
#include "isolette_cpp_pkg/test/thermostat_thermostat_gumbox_harness.hpp"
// 3f: the properties under the suite's profiles (links rapidcheck: suite.properties)
#include "thermostat_thermostat_gumbox_profiles.hpp"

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

// ---------------------------------------------------------------------------------------------------------------------
// 3e: the harness on hand-picked vectors: P against PS on lastCmd (In(lastCmd) is the installed value), and the
// fixture's faults found with their clauses

namespace th = thermostat_thermostat_gumbox;
using hamr::gumbox::harness::Kind;
using hamr::gumbox::harness::Phase;

static th::PreState vec(int32_t current, int32_t lower, int32_t upper, uint32_t lastCmd) {
    th::PreState p{};
    p.api_current_temp.degrees = current;
    p.api_desired_temp.lower.degrees = lower;
    p.api_desired_temp.upper.degrees = upper;
    p.In_lastCmd = lastCmd;
    return p;
}

class ThermostatHarness : public ::testing::Test {
protected:
    void SetUp() override { fixture::fault = Fault::None; }
    void TearDown() override { fixture::fault = Fault::None; }
    th::Harness h;
};

TEST_F(ThermostatHarness, InitializeAndItsFault) {
    th::Trial t = h.testInitialize();
    EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Pass) << t.outcome.describe();
    EXPECT_EQ(t.post.post_lastCmd, static_cast<uint32_t>(hamr_Isolette_Data_Model_On_Off_Off));
    fixture::fault = Fault::InitOn;
    t = h.testInitialize();
    EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Fail);
    EXPECT_EQ(t.outcome.phase, Phase::Initialize);
    EXPECT_EQ(t.outcome.clauseId, "REQ_THERM_1");
}

TEST_F(ThermostatHarness, PSInstallsTheStateThatPObserves) {
    // in range: heat_control must stay In(lastCmd); initialized lastCmd is Off, the PS vector supplies Onn
    const th::PreState in = vec(98, 97, 100, hamr_Isolette_Data_Model_On_Off_Onn);
    const th::Trial ps = h.testComputePS(th::Trigger::timeTriggered, in);
    ASSERT_EQ(ps.outcome.kind, Kind::Post_Condition_Pass) << ps.outcome.describe();
    EXPECT_EQ(ps.post.api_heat_control, static_cast<uint32_t>(hamr_Isolette_Data_Model_On_Off_Onn));
    EXPECT_EQ(ps.post.post_lastCmd, static_cast<uint32_t>(hamr_Isolette_Data_Model_On_Off_Onn));
    const th::Trial p = h.testComputeP(th::Trigger::timeTriggered, in);
    ASSERT_EQ(p.outcome.kind, Kind::Post_Condition_Pass) << p.outcome.describe();
    EXPECT_EQ(p.pre.In_lastCmd, static_cast<uint32_t>(hamr_Isolette_Data_Model_On_Off_Off));
    EXPECT_EQ(p.post.api_heat_control, static_cast<uint32_t>(hamr_Isolette_Data_Model_On_Off_Off));
}

TEST_F(ThermostatHarness, FaultsFailTheirClauses) {
    fixture::fault = Fault::Boundary;             // at the lower bound it turns the heat on: the in-range case breaks
    th::Trial t = h.testComputePS(th::Trigger::timeTriggered, vec(97, 97, 100, hamr_Isolette_Data_Model_On_Off_Off));
    EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Fail) << t.outcome.describe();
    EXPECT_EQ(t.outcome.clauseKind, "compute case");
    EXPECT_EQ(t.outcome.clauseId, "REQ_THERM_4");
    fixture::fault = Fault::MissedStateUpdate;    // below: heat on, but lastCmd not updated
    t = h.testComputePS(th::Trigger::timeTriggered, vec(96, 97, 100, hamr_Isolette_Data_Model_On_Off_Off));
    EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Fail) << t.outcome.describe();
    EXPECT_EQ(t.outcome.clauseId, "lastCmd");
    fixture::fault = Fault::WrongOutput;          // the display shows the lower set point
    t = h.testComputePS(th::Trigger::timeTriggered, vec(99, 97, 100, hamr_Isolette_Data_Model_On_Off_Off));
    EXPECT_EQ(t.outcome.kind, Kind::Post_Condition_Fail) << t.outcome.describe();
    EXPECT_EQ(t.outcome.clauseId, "REQ_THERM_7");
}

TEST_F(ThermostatHarness, AssumesDiscard) {
    th::Trial t = h.testComputePS(th::Trigger::timeTriggered, vec(98, 100, 97, hamr_Isolette_Data_Model_On_Off_Off));
    EXPECT_EQ(t.outcome.kind, Kind::Pre_Condition_Unsat);
    EXPECT_EQ(t.outcome.clauseId, "ASSM_LDT_LE_UDT");
    t = h.testComputePS(th::Trigger::timeTriggered, vec(94, 97, 100, hamr_Isolette_Data_Model_On_Off_Off));
    EXPECT_EQ(t.outcome.kind, Kind::Pre_Condition_Unsat);
    EXPECT_EQ(t.outcome.clauseId, "ASSM_CT_Range");
}

TEST_F(ThermostatHarness, AnEnumOutsideItsLiteralsIsAnAdapterError) {
    th::Trial t = h.testComputePS(th::Trigger::timeTriggered, vec(98, 97, 100, 2));
    // CEP-Pre validates the state it reads first: an invalid input, not a pass
    EXPECT_TRUE(t.outcome.kind == Kind::Evaluation_Error || t.outcome.kind == Kind::Adapter_Error) << t.outcome.describe();
    EXPECT_TRUE(t.outcome.failed());
}

// ---------------------------------------------------------------------------------------------------------------------
// 3f: the thermostat's property: useful with the generated narrowing (current_temp within ASSM_CT_Range) and given up
// without it; each fault found with its clause

namespace tp = thermostat_thermostat_gumbox_profiles;

static th::Configuration thermostatConfig(bool wide) {
    return wide ? th::Configuration::of<tp::Wide>("wide", "Wide") : th::Configuration::of<tp::Profile>("default", "Profile");
}

TEST_F(ThermostatHarness, NarrowingMakesThePropertyUseful) {
    th::PropertyReport r = th::runProperty(thermostatConfig(false), th::Trigger::timeTriggered);
    EXPECT_EQ(r.rc.kind, hamr::rc_compat::Kind::Success) << r.describe();
    EXPECT_EQ(r.rc.numSuccess, 100);
    r = th::runProperty(thermostatConfig(true), th::Trigger::timeTriggered);
    EXPECT_EQ(r.rc.kind, hamr::rc_compat::Kind::GaveUp) << r.describe();
    EXPECT_GT(r.discards["Isolette_System_Instance.thermostat.thermostat integration assume ASSM_CT_Range"], 1000);
}

TEST_F(ThermostatHarness, PropertiesFindEachFault) {
    struct Case { Fault f; const char *id; };
    const Case cases[] = {{Fault::Boundary, "REQ_THERM_4"}, {Fault::MissedStateUpdate, "lastCmd"}, {Fault::WrongOutput, "REQ_THERM_7"}};
    for (const Case &k : cases) {
        fixture::fault = k.f;
        const th::PropertyReport r = th::runProperty(thermostatConfig(false), th::Trigger::timeTriggered);
        ASSERT_TRUE(r.hasFailure) << k.id << ": " << r.describe();
        EXPECT_EQ(r.failure.outcome.clauseId, k.id) << r.describe();
        EXPECT_EQ(r.failure.outcome.identity(), r.identity);
    }
    fixture::fault = Fault::InitOn;
    const th::Trial init = th::runInitialize();
    EXPECT_EQ(init.outcome.clauseId, "REQ_THERM_1");
}

// ---------------------------------------------------------------------------------------------------------------------
// 3f2: shrinking: a boundary fault shrinks to the boundary; with two faults the minimal case keeps the first failure's
// identity (cases failing the other way are refused), and the minimal vector stays in the generator's domain

static void expectInDomain(const th::PreState &p) {
    EXPECT_GE(p.api_current_temp.degrees, 95);      // ASSM_CT_Range, narrowed
    EXPECT_LE(p.api_current_temp.degrees, 104);
    EXPECT_GE(p.api_desired_temp.lower.degrees, 95);  // the profile's operating range, ordered
    EXPECT_LE(p.api_desired_temp.lower.degrees, p.api_desired_temp.upper.degrees);
    EXPECT_LE(p.api_desired_temp.upper.degrees, 104);
    EXPECT_LT(p.In_lastCmd, 2u);                    // an On_Off literal
}

TEST_F(ThermostatHarness, ABoundaryFaultShrinksToTheBoundary) {
    fixture::fault = Fault::Boundary;
    const th::PropertyReport r = th::runProperty(thermostatConfig(false), th::Trigger::timeTriggered);
    ASSERT_TRUE(r.hasFailure) << r.describe();
    EXPECT_EQ(r.failure.outcome.clauseId, "REQ_THERM_4");
    EXPECT_EQ(r.failure.pre.api_current_temp.degrees, r.failure.pre.api_desired_temp.lower.degrees) << r.describe();
    EXPECT_GT(r.rc.shrinksAccepted, 0) << r.describe();
    expectInDomain(r.failure.pre);
}

TEST_F(ThermostatHarness, TwoFaultsKeepTheFirstIdentity) {
    fixture::fault = Fault::TwoFaults;              // Boundary (REQ_THERM_4) and MissedStateUpdate (lastCmd)
    for (std::uint64_t seed : {0u, 1u, 2u, 3u}) {
        th::Configuration c = thermostatConfig(false);
        c.seed = seed;
        const th::PropertyReport r = th::runProperty(c, th::Trigger::timeTriggered);
        ASSERT_TRUE(r.hasFailure) << r.describe();
        EXPECT_EQ(r.failure.outcome.identity(), r.identity) << r.describe();
        expectInDomain(r.failure.pre);
        // lastCmd, the general guarantee, comes first: with lastCmd kept, the boundary fault alone cannot break REQ_THERM_4
        EXPECT_EQ(r.failure.outcome.clauseId, "lastCmd") << r.describe();
        std::cout << "seed " << seed << ": " << r.identity << ", " << r.otherFailures << " cases failing otherwise refused"
                  << std::endl;
    }
}

// review fix P2-3: case coverage -- each compute case's assume counted over the trials; one a profile never reaches is
// reported (its guarantee untested), while the property still passes
struct NeverAbove : tp::Profile {
    // current_temp at most 95, the set points at least 95: current > upper (REQ_THERM_3) never holds
    static rc::Gen<hamr_Isolette_Data_Model_Temp> api_current_temp() {
        return rc::gen::just(hamr_Isolette_Data_Model_Temp{95});
    }
};

TEST_F(ThermostatHarness, CaseCoverage) {
    th::PropertyReport r = th::runProperty(thermostatConfig(false), th::Trigger::timeTriggered);
    ASSERT_EQ(r.rc.kind, hamr::rc_compat::Kind::Success) << r.describe();
    for (const char *k : {"REQ_THERM_2", "REQ_THERM_3", "REQ_THERM_4"}) {
        EXPECT_GT(r.cases[k], 0) << k << "\n" << r.describe();
    }
    EXPECT_TRUE(r.uncoveredCases().empty());
    r = th::runProperty(th::Configuration::of<NeverAbove>("neverAbove", "NeverAbove"), th::Trigger::timeTriggered);
    EXPECT_TRUE(r.ok()) << r.describe();
    ASSERT_EQ(r.uncoveredCases().size(), 1u) << r.describe();
    EXPECT_EQ(r.uncoveredCases()[0], "REQ_THERM_3");
    EXPECT_NE(r.describe().find("compute case REQ_THERM_3: its assume held in 0 trials (not covered)"), std::string::npos);
}
