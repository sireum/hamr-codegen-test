#include "gumbox_types_cpp_pkg/user_headers/proc_invariantOnly_src.hpp"
#include "gumbox_types_cpp_pkg/base_headers/enum_converter.hpp"

// Milestone 3 fixture (3a'): the invariant-only thread forwards its sample's level (its only contract is Sample_i's
// invariant on its input).

//=================================================
//  I n i t i a l i z e    E n t r y    P o i n t
//=================================================
void proc_invariantOnly::initialize()
{
    gumbox_types_cpp_pkg_interfaces::msg::Integer32 level;
    level.data = 0;
    put_level(level);
}

//=================================================
//  C o m p u t e    E n t r y    P o i n t
//=================================================
void proc_invariantOnly::timeTriggered()
{
    put_level(get_one().level);
}
