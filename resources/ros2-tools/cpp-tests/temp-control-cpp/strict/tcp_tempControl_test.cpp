// Milestone 3 fixture (3a'): the temperature controller's C++ fixture checked through the test API -- the correct
// behavior and each deliberate fault's observable effect (fixture_control.hpp), until the property tests (3e, 3f)
// check the contracts themselves. One binary: tcp_tempControl_TEST_LIBRARIES links the sensor's and the operator
// interface's libraries.
#include <gtest/gtest.h>

#include <algorithm>
#include <csignal>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <sstream>
#include <string>
#include <vector>

#include <sys/wait.h>
#include <unistd.h>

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

// ---------------------------------------------------------------------------------------------------------------------
// 3g: the crash supervisor.  The generated property test tcp_tempControl_gumbox_test (beside this binary) runs with a
// crash fault that HAMR_FIXTURE_FAULT selects (fixture_control.hpp): its supervisor reports the crash -- how the child
// died, the test, the property, the case, the phase, the unminimized vector and its replay test --, writes a result
// file with the tests the child completed and the crash, and exits with 1.  Without a crash it passes the child's
// status and result file on; without a supervisor (HAMR_GUMBOX_NO_SUPERVISOR) the process just dies.

namespace supervised {

std::string slurp(const std::string &path) {
    std::ifstream in(path);
    std::stringstream s;
    s << in.rdbuf();
    return s.str();
}

// the directory of this test binary, where colcon builds the property tests too
std::string binDir() {
    char buf[4096];
    const ssize_t n = readlink("/proc/self/exe", buf, sizeof buf - 1);
    const std::string self = n > 0 ? std::string(buf, static_cast<std::size_t>(n)) : std::string();
    return self.substr(0, self.find_last_of('/'));
}

struct Run {
    int status = -1;  // std::system's
    std::string out;  // the property test's output
    std::string xml;  // its result file
    bool has(const std::string &s) const { return out.find(s) != std::string::npos; }
    bool xmlHas(const std::string &s) const { return xml.find(s) != std::string::npos; }
    bool exitedWith(int code) const { return WIFEXITED(status) && WEXITSTATUS(status) == code; }
};

// (its result file and output go to a temporary directory, removed afterwards: a result file left in the build
// directory would be counted by colcon test-result)
Run run(const std::string &fault, const std::string &env = "") {
    const std::string bin = binDir() + "/tcp_tempControl_gumbox_test";
    const char *tmp = std::getenv("TMPDIR");
    std::string dir = std::string(tmp != nullptr && *tmp != 0 ? tmp : "/tmp") + "/hamr_supervisor_XXXXXX";
    Run r;
    if (mkdtemp(&dir[0]) == nullptr) {
        r.out = "no temporary directory";
        return r;
    }
    const std::string xml = dir + "/result.xml", log = dir + "/output.log";
    const std::string cmd = env + " HAMR_FIXTURE_FAULT=" + fault + " '" + bin + "' --gtest_output=xml:" + xml + " > " +
                            log + " 2>&1";
    r.status = std::system(cmd.c_str());
    r.out = slurp(log);
    r.xml = slurp(xml);
    std::remove(xml.c_str());
    std::remove(log.c_str());
    rmdir(dir.c_str());
    std::cout << "---- " << fault << " (" << env << "): status " << r.status << " ----\n" << r.out
              << "\n---- result file ----\n" << r.xml << "---- end ----" << std::endl;
    return r;
}

}  // namespace supervised

TEST(Supervisor, APassingRunKeepsTheChildsStatusAndResult) {
    const supervised::Run r = supervised::run("None");
    EXPECT_TRUE(r.exitedWith(0)) << r.status;
    EXPECT_FALSE(r.has("[HAMR supervisor]"));
    EXPECT_TRUE(r.xmlHas("<testsuites tests=\"4\" failures=\"0\" disabled=\"0\" errors=\"0\""));  // gtest's own
}

TEST(Supervisor, ACrashInATrial) {
    const supervised::Run r = supervised::run("CrashInHandler");
    EXPECT_TRUE(r.exitedWith(1)) << r.status;
    for (const char *part : {"[HAMR supervisor] CRASH: the test process killed by signal 11", "during an invocation",
                             "  test: tcp_tempControl_gumbox.compute_tempChanged\n",
                             "  during: tcp_tempControl.tempChanged[default], case ", ", phase call\n",
                             "  form PS, trigger tempChanged, seed 0, configuration default, profile Profile\n",
                             "model TempControlSystem_Instance, thread TempControlSystem_Instance.tcp.tempControl",
                             "the vector (unminimized):\nhamr-replay 1\n", "\nform PS\n",
                             "#include \"temp_control_cpp_pkg/test/tcp_tempControl_gumbox_harness.hpp\"",
                             "TEST(Replay, tcp_tempControl_tempChanged_crash_",
                             "h.testReplay(tcp_tempControl_gumbox::Trigger::tempChanged,",
                             "EXPECT_EXIT(replay(), ::testing::ExitedWithCode(0), \"\")"}) {
        EXPECT_TRUE(r.has(part)) << part;
    }
    EXPECT_FALSE(r.has("(a shrink candidate)"));
    // the result file: the initialization passed, the trigger's test crashed, the others never ran
    EXPECT_TRUE(r.xmlHas("<testsuites tests=\"2\" failures=\"1\""));
    EXPECT_TRUE(r.xmlHas("<testcase name=\"initialize\" status=\"run\" result=\"completed\""));
    EXPECT_TRUE(r.xmlHas("<testcase name=\"compute_tempChanged\""));
    EXPECT_TRUE(r.xmlHas("<failure message=\"CRASH: the test process killed by signal 11"));
    EXPECT_FALSE(r.xmlHas("compute_fanAck"));
}

// P form: the vector recorded before the call is the inputs with the state the trial observed (the initialized
// controller's: a reading of 72, the set point 70..80, the fan Off), not the generated pre-state
TEST(Supervisor, ACrashInAPFormTrialRecordsTheObservedState) {
    const supervised::Run r = supervised::run("CrashInHandler", "HAMR_FIXTURE_FORM=P");
    EXPECT_TRUE(r.exitedWith(1)) << r.status;
    EXPECT_TRUE(r.has("killed by signal 11"));
    EXPECT_TRUE(r.has("  form P, trigger tempChanged, seed 0, configuration default, profile Profile\n"));
    EXPECT_TRUE(r.has("\nform P\n"));  // the record's form
    EXPECT_TRUE(r.has("\"In_latestTemp\" : { \"type\" : \"TempControl.Temperature\",\"degrees\" : 72,"));
    EXPECT_TRUE(r.has("\"In_currentFanState\" : { \"type\" : \"TempControl.FanCmd\",\"value\" : \"Off\"}"));
    EXPECT_TRUE(r.has("\"degrees\" : 70,"));
}

TEST(Supervisor, ACrashWhileShrinking) {
    const supervised::Run r = supervised::run("CrashWhileShrinking");
    EXPECT_TRUE(r.exitedWith(1)) << r.status;
    EXPECT_TRUE(r.has("killed by signal 11"));
    EXPECT_TRUE(r.has("  test: tcp_tempControl_gumbox.compute_tempChanged\n"));
    EXPECT_TRUE(r.has(" (a shrink candidate), phase call\n"));
}

TEST(Supervisor, ACrashInTheConstruction) {
    const supervised::Run r = supervised::run("CrashInInitialize");
    EXPECT_TRUE(r.exitedWith(1)) << r.status;
    EXPECT_TRUE(r.has("killed by signal 6"));
    EXPECT_TRUE(r.has("  test: tcp_tempControl_gumbox.initialize\n"));
    EXPECT_TRUE(r.has("  during: tcp_tempControl.initialize, phase construction\n"));
    EXPECT_TRUE(r.has("const tcp_tempControl_gumbox::Trial t = h.testInitialize();"));
    EXPECT_FALSE(r.has("the vector (unminimized)"));  // the initialization has no vector
    EXPECT_TRUE(r.xmlHas("<testsuites tests=\"1\" failures=\"1\""));
}

TEST(Supervisor, ACrashInTheTeardown) {
    const supervised::Run r = supervised::run("CrashInTeardown");
    EXPECT_TRUE(r.exitedWith(1)) << r.status;
    EXPECT_TRUE(r.has("killed by signal 6"));
    EXPECT_TRUE(r.has("  during: tcp_tempControl.initialize, phase teardown\n"));
}

TEST(Supervisor, AnExitDuringAnInvocation) {
    const supervised::Run r = supervised::run("ExitInHandler");
    EXPECT_TRUE(r.exitedWith(1)) << r.status;  // the child exited with 0: still a crash
    EXPECT_TRUE(r.has("CRASH: the test process exited with status 0 during an invocation"));
    EXPECT_TRUE(r.has("  test: tcp_tempControl_gumbox.compute_tempChanged\n"));
    EXPECT_TRUE(r.has(", phase call\n"));
}

TEST(Supervisor, ACrashAfterTheTestsFinished) {
    const supervised::Run r = supervised::run("CrashAtExit");
    EXPECT_TRUE(r.exitedWith(1)) << r.status;
    EXPECT_TRUE(r.has("CRASH: the test process killed by signal 6"));
    EXPECT_TRUE(r.has(" after its tests finished (in its exit: static destructors, atexit handlers)\n"));
    EXPECT_TRUE(r.has("  the last invocation (completed): tcp_tempControl.setPoint[default], case "));
    EXPECT_TRUE(r.has(", phase after completion\n"));
    EXPECT_TRUE(r.has("(the crash happened after this invocation: its replay may not reproduce it)"));
    // the four tests passed; the crash is a case of its own, appended to gtest's own file (milestone review P2-8):
    // its timestamp and the properties' recorded trials are kept
    EXPECT_TRUE(r.xmlHas("<testsuites tests=\"5\" failures=\"1\""));
    EXPECT_TRUE(r.xmlHas("<testsuite name=\"hamr_supervisor\""));
    EXPECT_TRUE(r.xmlHas("timestamp=\""));
    EXPECT_TRUE(r.xmlHas("hamr_trials_0"));
}

TEST(Supervisor, UnsupervisedTheProcessJustDies) {
    const supervised::Run r = supervised::run("CrashInHandler", "HAMR_GUMBOX_NO_SUPERVISOR=1");
    EXPECT_TRUE((WIFSIGNALED(r.status) && WTERMSIG(r.status) == SIGSEGV) || r.exitedWith(128 + SIGSEGV)) << r.status;
    EXPECT_FALSE(r.has("[HAMR supervisor]"));
    EXPECT_TRUE(r.xml.empty());
}

// ---------------------------------------------------------------------------------------------------------------------
// Milestone review (P1-3): a printed replay test runs the configuration's test_reset() before its trial, as the property
// did.  ResetDependent breaks the contract only after the reset has run: the property finds it, the printed replay's
// way (the reset, then the record) reproduces it, a harness without the reset does not.
#include "tcp_tempControl_gumbox_configs.hpp"

TEST(ReplayReset, APrintedReplayRunsTheConfigurationsReset) {
    namespace tg = tcp_tempControl_gumbox;
    fixture::fault = Fault::ResetDependent;
    fixture::armed = false;
    tg::Options o;
    o.testReset = tcp_tempControl_gumbox_configs::test_reset;
    const tg::PropertyReport r =
        tg::runProperty(tcp_tempControl_gumbox_configs::configurations().front(), tg::Trigger::tempChanged, o);
    ASSERT_TRUE(r.hasFailure) << r.describe();
    const std::string text = r.replayTest();
    EXPECT_NE(text.find("#include \"tcp_tempControl_gumbox_configs.hpp\""), std::string::npos) << text;
    EXPECT_NE(text.find("o.testReset = tcp_tempControl_gumbox_configs::test_reset;"), std::string::npos) << text;
    EXPECT_NE(text.find("tcp_tempControl_gumbox::Harness h(o);"), std::string::npos) << text;
    fixture::armed = false;
    {
        tg::Harness h(o);  // what the printed test does
        const tg::Trial t = h.testReplay(tg::Trigger::tempChanged, r.replayRecord());
        EXPECT_EQ(t.outcome.identity(), r.identity) << t.outcome.describe();
    }
    fixture::armed = false;
    {
        tg::Harness h;  // without the reset: the failure is gone
        const tg::Trial t = h.testReplay(tg::Trigger::tempChanged, r.replayRecord());
        EXPECT_TRUE(t.outcome.passed()) << t.outcome.describe();
    }
    // the crash supervisor's replay test of a trial runs it too
    hamr::gumbox::supervisor::Invocation v;
    v.property = r.property;
    v.phase = "call";
    v.form = "PS";
    v.trigger = "tempChanged";
    v.harness = "tcp_tempControl_gumbox";
    v.include = "temp_control_cpp_pkg/test/tcp_tempControl_gumbox_harness.hpp";
    v.record = r.replayRecord();
    const std::string crash = hamr::gumbox::supervisor::replayTest(v, "killed by signal 11");
    EXPECT_NE(crash.find("#include \"tcp_tempControl_gumbox_configs.hpp\""), std::string::npos) << crash;
    EXPECT_NE(crash.find("o.testReset = tcp_tempControl_gumbox_configs::test_reset;"), std::string::npos) << crash;
    EXPECT_NE(crash.find("tcp_tempControl_gumbox::Harness h(o);"), std::string::npos) << crash;
    fixture::fault = Fault::None;
    fixture::armed = false;
}

// ---------------------------------------------------------------------------------------------------------------------
// Milestone review (the plan's generator checks): the shrink domain stays in range -- every reading RapidCheck makes,
// the shrink candidates of a failure included, lies in currentTempRange (-40..122), which narrows the generator -- and
// the distribution at fixed seeds: every enum literal, both ends of the narrowed range, exactly the trigger's event.
#include <set>

namespace shrinkdomain {
inline std::vector<float> readings;
struct Recording : tcp_tempControl_gumbox_profiles::Profile {
    static rc::Gen<hamr_TempControl_Temperature> api_currentTemp() {
        return rc::gen::map(tcp_tempControl_gumbox_profiles::Profile::api_currentTemp(), [](hamr_TempControl_Temperature t) {
            readings.push_back(t.degrees);
            return t;
        });
    }
};
}  // namespace shrinkdomain

TEST(Generators, ShrinkCandidatesStayInTheirDomain) {
    namespace tg = tcp_tempControl_gumbox;
    fixture::fault = Fault::Boundary;  // broken at latest == low: found, then shrunk
    shrinkdomain::readings.clear();
    const tg::Configuration c = tg::Configuration::of<shrinkdomain::Recording>("recording", "Recording");
    const tg::PropertyReport r = tg::runProperty(c, tg::Trigger::tempChanged);
    fixture::fault = Fault::None;
    ASSERT_TRUE(r.hasFailure) << r.describe();
    EXPECT_GT(r.trials, r.passed) << "no shrinking";
    ASSERT_FALSE(shrinkdomain::readings.empty());
    for (float d : shrinkdomain::readings) {
        EXPECT_TRUE(d >= -40.0f && d <= 122.0f) << d;
    }
}

TEST(Generators, DistributionAtFixedSeeds) {
    namespace tg = tcp_tempControl_gumbox;
    std::set<uint32_t> fans, units;
    int low = 0, high = 0;
    for (tg::Trigger trig : tg::triggers()) {
        const rc::Gen<tg::PreState> g = tg::preState<tg::DefaultProfile>(trig);
        for (int i = 0; i < 2000; i++) {
            const tg::PreState p = g(rc::Random(rc::Random::Key{{static_cast<uint64_t>(i) + 1u, 7u, 7u, 7u}}), i % 101).value();
            EXPECT_EQ(p.api_tempChanged_present, trig == tg::Trigger::tempChanged);
            EXPECT_EQ(p.api_fanAck_present, trig == tg::Trigger::fanAck);
            EXPECT_EQ(p.api_setPoint_present, trig == tg::Trigger::setPoint);
            fans.insert(p.In_currentFanState);
            units.insert(static_cast<uint32_t>(p.api_currentTemp.unit));
            const float d = p.api_currentTemp.degrees;
            EXPECT_TRUE(d >= -40.0f && d <= 122.0f) << d;
            low += d == -40.0f;
            high += d == 122.0f;
        }
    }
    EXPECT_EQ(fans.size(), 2u);
    EXPECT_EQ(units.size(), 3u);
    EXPECT_GT(low, 0);
    EXPECT_GT(high, 0);
}

// ---------------------------------------------------------------------------------------------------------------------
// 3h: the supervisor's reading of the pipe, on bytes made here (Watch, judge): frames split across reads, a truncated
// frame at the child's end, an oversized or zero length, a field overrunning its frame, an unknown frame type, and a
// child that ends before writing anything (as one whose exec failed: status 127)

namespace frames {

namespace sv = hamr::gumbox::supervisor;

// the wait status of a child that exits with code, or dies by signal sig
int statusOf(int code, int sig = 0) {
    const pid_t pid = fork();
    if (pid == 0) {
        if (sig != 0) {
            signal(sig, SIG_DFL);
            raise(sig);
        }
        _exit(code);
    }
    int status = 0;
    waitpid(pid, &status, 0);
    return status;
}

sv::Invocation invocation() {
    sv::Invocation v;
    v.property = "tcp_tempControl.tempChanged[default]";
    v.form = "PS";
    v.trigger = "tempChanged";
    v.phase = "construction";
    v.record = "a record";
    v.fingerprint = "a fingerprint";
    return v;
}

// a whole run's frames: a test with one completed invocation, then the end of the tests
std::string wholeRun() {
    return sv::frame::make('T', {"tcp_tempControl_gumbox.compute_tempChanged"}) + sv::frame::make('B', invocation().fields()) +
           sv::frame::make('P', {"call", "0", ""}) + sv::frame::make('E', {}) +
           sv::frame::make('t', {"tcp_tempControl_gumbox.compute_tempChanged", "passed", "3"}) + sv::frame::make('X', {"0"});
}

// judge's report (its standard output) and result
std::string judged(const sv::Watch &w, int status, int *code) {
    testing::internal::CaptureStdout();
    *code = sv::judge(w, status, "");
    return testing::internal::GetCapturedStdout();
}

bool has(const std::string &s, const std::string &part) { return s.find(part) != std::string::npos; }

}  // namespace frames

TEST(SupervisorFrames, ARunReadByteByByteIsWhole) {
    const std::string bytes = frames::wholeRun();
    hamr::gumbox::supervisor::Watch w;
    for (char c : bytes) {
        w.take(&c, 1);
    }
    EXPECT_FALSE(w.malformed);
    EXPECT_TRUE(w.finished);
    EXPECT_FALSE(w.open);
    EXPECT_TRUE(w.hasCompleted);
    EXPECT_EQ(w.lastCompleted.phase, "call");
    ASSERT_EQ(w.tests.size(), 1u);
    EXPECT_EQ(w.tests[0].result, "passed");
    int code = -1;
    EXPECT_EQ(frames::judged(w, frames::statusOf(0), &code), "");
    EXPECT_EQ(code, 0);
    EXPECT_EQ(frames::judged(w, frames::statusOf(3), &code), "");
    EXPECT_EQ(code, 3);  // the child's own status, passed on
}

TEST(SupervisorFrames, AFrameTruncatedByTheChildsEndIsACrashDuringTheInvocation) {
    const std::string begin = hamr::gumbox::supervisor::frame::make('B', frames::invocation().fields());
    const std::string phase = hamr::gumbox::supervisor::frame::make('P', {"call", "0", ""});
    hamr::gumbox::supervisor::Watch w;
    const std::string bytes = begin + phase.substr(0, phase.size() - 2);  // the child ended in the middle of a frame
    w.take(bytes.data(), bytes.size());
    EXPECT_FALSE(w.malformed);
    EXPECT_TRUE(w.open);
    EXPECT_EQ(w.current.phase, "construction");  // the truncated phase change was not taken
    int code = -1;
    const std::string report = frames::judged(w, frames::statusOf(0), &code);
    EXPECT_EQ(code, 1);
    EXPECT_TRUE(frames::has(report, "CRASH: the test process exited with status 0 during an invocation")) << report;
    EXPECT_TRUE(frames::has(report, "phase construction")) << report;
    EXPECT_TRUE(frames::has(report, "TEST(Replay, ")) << report;
}

TEST(SupervisorFrames, OversizedAndZeroLengthsAreMalformed) {
    for (std::uint32_t len : {hamr::gumbox::supervisor::kMaxFrame + 1u, 0u}) {
        std::string bytes;
        hamr::gumbox::supervisor::frame::putU32(bytes, len);
        bytes += "X";
        hamr::gumbox::supervisor::Watch w;
        w.take(bytes.data(), bytes.size());
        EXPECT_TRUE(w.malformed) << len;
        const std::string after = hamr::gumbox::supervisor::frame::make('X', {"0"});
        w.take(after.data(), after.size());  // nothing more is read
        EXPECT_FALSE(w.finished) << len;
        int code = -1;
        const std::string report = frames::judged(w, frames::statusOf(0), &code);
        EXPECT_EQ(code, 1) << len;
        EXPECT_TRUE(frames::has(report, "after writing a record the supervisor could not read")) << report;
    }
}

TEST(SupervisorFrames, AFieldOverrunningItsFrameAndAnUnknownTypeAreMalformed) {
    std::string body = "T";
    hamr::gumbox::supervisor::frame::putU32(body, 10);  // a 10-byte field in a frame that holds 3
    body += "abc";
    std::string overrun;
    hamr::gumbox::supervisor::frame::putU32(overrun, static_cast<std::uint32_t>(body.size()));
    overrun += body;
    for (const std::string &bytes : {overrun, hamr::gumbox::supervisor::frame::make('Q', {"?"}),
                                     hamr::gumbox::supervisor::frame::make('X', {"0", "1"})}) {
        hamr::gumbox::supervisor::Watch w;
        w.take(bytes.data(), bytes.size());
        EXPECT_TRUE(w.malformed);
        int code = -1;
        (void) frames::judged(w, frames::statusOf(0), &code);
        EXPECT_EQ(code, 1);
    }
}

TEST(SupervisorFrames, ACompleteRunFollowedByACutRecordOrABadResultIsMalformed) {
    // (milestone review P2-7) a whole run, then the start of another record, and a clean exit: not a pass
    const std::string run = frames::wholeRun();
    const std::string extra = hamr::gumbox::supervisor::frame::make('T', {"late"});
    hamr::gumbox::supervisor::Watch w;
    const std::string bytes = run + extra.substr(0, extra.size() - 3);
    w.take(bytes.data(), bytes.size());
    EXPECT_TRUE(w.finished);
    EXPECT_FALSE(w.malformed);  // nothing wrong yet: the record may still come
    int code = -1;
    const std::string report = frames::judged(w, frames::statusOf(0), &code);
    EXPECT_EQ(code, 1);
    EXPECT_TRUE(frames::has(report, "could not read (one cut short at its end)")) << report;
    // the tests' end with a result that is not a number
    hamr::gumbox::supervisor::Watch g;
    const std::string garbage = hamr::gumbox::supervisor::frame::make('X', {"garbage"});
    g.take(garbage.data(), garbage.size());
    EXPECT_TRUE(g.malformed);
    EXPECT_FALSE(g.finished);
    (void) frames::judged(g, frames::statusOf(0), &code);
    EXPECT_EQ(code, 1);
}

TEST(SupervisorFrames, AChildThatEndsBeforeWritingAnythingIsReported) {
    hamr::gumbox::supervisor::Watch w;  // as a child whose exec failed: nothing read, status 127
    int code = -1;
    const std::string report = frames::judged(w, frames::statusOf(127), &code);
    EXPECT_EQ(code, 1);
    EXPECT_TRUE(frames::has(report, "CRASH: the test process exited with status 127 before its tests finished, before any invocation"))
        << report;
    const std::string killed = frames::judged(w, frames::statusOf(0, SIGKILL), &code);
    EXPECT_EQ(code, 1);
    EXPECT_TRUE(frames::has(killed, "killed by signal 9")) << killed;
}

// ---------------------------------------------------------------------------------------------------------------------
// 3g: a crash's replay test as the supervisor printed it (Supervisor.ACrashInATrial, Jazzy), pasted verbatim: on the
// correct controller the vector runs and meets its contract, so it passes (as it will once a crash is fixed)
// The replay of a crash of tcp_tempControl.tempChanged[default]: killed by signal 11 (Segmentation fault), phase call
// (unminimized; seed 0, configuration default, profile Profile, form PS;
//  model TempControlSystem_Instance, thread TempControlSystem_Instance.tcp.tempControl, contract b978e7286130a4a8, hamr-gumbox-c semantics 1; hamr-schema 1 sha3-256, pre-state schema 696fd99b1c5256d4, implementation 9cf048bb3d26da61)
// The trial runs in a child process (a gtest death test): this test fails while the crash reproduces and passes
// once the vector runs and meets its contract.
#include "temp_control_cpp_pkg/test/tcp_tempControl_gumbox_harness.hpp"
TEST(Replay, tcp_tempControl_tempChanged_crash_55a7ff88) {
  ::testing::FLAGS_gtest_death_test_style = "threadsafe";
  const auto replay = [] {
    tcp_tempControl_gumbox::Harness h;
    const tcp_tempControl_gumbox::Trial t = h.testReplay(tcp_tempControl_gumbox::Trigger::tempChanged,
        R"hamr(hamr-replay 1
model TempControlSystem_Instance
thread TempControlSystem_Instance.tcp.tempControl
contract b978e7286130a4a8b7f0f60162260d57c585c2ad392d6e7e81e5b6c1c6f73e3c
semantics hamr-gumbox-c semantics 1; hamr-schema 1 sha3-256
form PS
schedule none (unit)
configuration default seed=0 profile=Profile
implementation 9cf048bb3d26da617a1cfd0ce34e94441ef7001a81ee73967d726b110b2afda2
envelope {
  "envelope" : 1,
  "codec" : { "id" : "sergen-json", "version" : 1, "annotations" : { "pre" : "beb876545b4c733e8cc7ea178955448a3e482dbc47f0198b8ae4209a0e407516" } },
  "thread" : "TempControlSystem_Instance.tcp.tempControl",
  "predicate" : "CEP-Pre",
  "schema" : { "pre" : "696fd99b1c5256d4b0af2035ba26cb75293b42765352fd71c3325c095ca43044" },
  "pre" : {  "type" : "TempControl.TempControl_tcp_tempControl_PreState_Container_PS","In_currentFanState" : { "type" : "TempControl.FanCmd","value" : "Off"},"In_currentSetPoint" : { "type" : "TempControl.SetPoint","low" : { "type" : "TempControl.Temperature","degrees" : 104.765602,"unit" : { "type" : "TempControl.TempUnit","value" : "Fahrenheit"}},"high" : { "type" : "TempControl.Temperature","degrees" : 109.356293,"unit" : { "type" : "TempControl.TempUnit","value" : "Kelvin"}}},"In_latestTemp" : { "type" : "TempControl.Temperature","degrees" : -10,"unit" : { "type" : "TempControl.TempUnit","value" : "Fahrenheit"}},"api_tempChanged" : { "type" : "Some","value" : { "type" : "art.Empty"}},"api_fanAck" : { "type" : "None"},"api_setPoint" : { "type" : "None"},"api_currentTemp" : { "type" : "TempControl.Temperature","degrees" : 120,"unit" : { "type" : "TempControl.TempUnit","value" : "Fahrenheit"}}},
  "rawBits" : {}
}
)hamr");
    std::exit(t.outcome.passed() ? 0 : 1);
  };
  EXPECT_EXIT(replay(), ::testing::ExitedWithCode(0), "") << "the vector crashed (killed by signal 11 (Segmentation fault)) or did not meet its contract";
}

// and the same record with the crash fault, in a death test of the same form: the child dies of the crash
static const char *const kPrintedCrashRecord = R"hamr(hamr-replay 1
model TempControlSystem_Instance
thread TempControlSystem_Instance.tcp.tempControl
contract b978e7286130a4a8b7f0f60162260d57c585c2ad392d6e7e81e5b6c1c6f73e3c
semantics hamr-gumbox-c semantics 1; hamr-schema 1 sha3-256
form PS
schedule none (unit)
configuration default seed=0 profile=Profile
implementation 9cf048bb3d26da617a1cfd0ce34e94441ef7001a81ee73967d726b110b2afda2
envelope {
  "envelope" : 1,
  "codec" : { "id" : "sergen-json", "version" : 1, "annotations" : { "pre" : "beb876545b4c733e8cc7ea178955448a3e482dbc47f0198b8ae4209a0e407516" } },
  "thread" : "TempControlSystem_Instance.tcp.tempControl",
  "predicate" : "CEP-Pre",
  "schema" : { "pre" : "696fd99b1c5256d4b0af2035ba26cb75293b42765352fd71c3325c095ca43044" },
  "pre" : {  "type" : "TempControl.TempControl_tcp_tempControl_PreState_Container_PS","In_currentFanState" : { "type" : "TempControl.FanCmd","value" : "Off"},"In_currentSetPoint" : { "type" : "TempControl.SetPoint","low" : { "type" : "TempControl.Temperature","degrees" : 104.765602,"unit" : { "type" : "TempControl.TempUnit","value" : "Fahrenheit"}},"high" : { "type" : "TempControl.Temperature","degrees" : 109.356293,"unit" : { "type" : "TempControl.TempUnit","value" : "Kelvin"}}},"In_latestTemp" : { "type" : "TempControl.Temperature","degrees" : -10,"unit" : { "type" : "TempControl.TempUnit","value" : "Fahrenheit"}},"api_tempChanged" : { "type" : "Some","value" : { "type" : "art.Empty"}},"api_fanAck" : { "type" : "None"},"api_setPoint" : { "type" : "None"},"api_currentTemp" : { "type" : "TempControl.Temperature","degrees" : 120,"unit" : { "type" : "TempControl.TempUnit","value" : "Fahrenheit"}}},
  "rawBits" : {}
}
)hamr";

TEST(Replay, TheCrashReproducesWithItsFault) {
  ::testing::FLAGS_gtest_death_test_style = "threadsafe";
  ASSERT_EQ(setenv("HAMR_FIXTURE_FAULT", "CrashInHandler", 1), 0);  // read by the re-executed child (fixture_control.hpp)
  const auto replay = [] {
    tcp_tempControl_gumbox::Harness h;
    const tcp_tempControl_gumbox::Trial t = h.testReplay(tcp_tempControl_gumbox::Trigger::tempChanged, kPrintedCrashRecord);
    std::exit(t.outcome.passed() ? 0 : 1);
  };
  EXPECT_EXIT(replay(), ::testing::KilledBySignal(SIGSEGV), "");
  unsetenv("HAMR_FIXTURE_FAULT");
}
