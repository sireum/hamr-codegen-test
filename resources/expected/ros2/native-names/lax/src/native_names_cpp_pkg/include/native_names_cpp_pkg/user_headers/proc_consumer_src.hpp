#include "native_names_cpp_pkg/base_headers/proc_consumer_base_src.hpp"

// Content between markers will be preserved if codegen is rerun

class proc_consumer : public proc_consumer_base
{
public:
    proc_consumer();

private:
    //=================================================
    //  I n i t i a l i z e    E n t r y    P o i n t
    //=================================================
    void initialize();

    //=================================================
    //  C o m p u t e    E n t r y    P o i n t
    //=================================================
    void handle_turtlePose(const turtlesim::msg::Pose::SharedPtr msg);
    void handle_geometryPose(const geometry_msgs::msg::Pose::SharedPtr msg);
    void handle_ownPose(const native_names_cpp_pkg_interfaces::msg::Pose::SharedPtr msg);

    //=================================================
    //  Include any additional declarations here
    //=================================================
    // Additions within these tags will be preserved when re-running Codegen

    // Additions within these tags will be preserved when re-running Codegen
};
