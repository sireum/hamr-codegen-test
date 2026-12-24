#include "gumbox_types_cpp_pkg/user_headers/proc_mirrorReader_src.hpp"
#include "gumbox_types_cpp_pkg/base_headers/enum_converter.hpp"
#include "fixture_control.hpp"

// Milestone 3 fixture (3a'): the mirror reader keeps the platform-provided Pose's mirror field x, unless
// fixture::fault selects MirrorY (fixture_control.hpp).

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_mirrorReader::initialize()
{
    lastX.data = 0.0f;
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_mirrorReader::handle_pose(const turtlesim::msg::Pose msg)
{
    lastX.data = fixture::has(fixture::Fault::MirrorY) ? msg.y : msg.x;
}
