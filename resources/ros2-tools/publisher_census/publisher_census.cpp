// Counts, per topic, the messages each publisher sends, by the publisher's gid -- which rclpy's
// message info does not carry.  Used by topic_parity_test.py (doc/Ros2PythonNodes-design.md,
// milestone 4): on a topic several generated nodes publish to, every one of them must be heard.
//
// Run it on Fast DDS (RMW_IMPLEMENTATION=rmw_fastrtps_cpp), which reports the publisher's GUID as
// its gid, as the graph does; Cyclone DDS reports the sample's instance handle instead.
//
// Usage: publisher_census <seconds> <topic>=<type> ...
// Prints one line per (topic, publisher gid): CENSUS <topic> <gid hex> <count>
#include <chrono>
#include <cstdio>
#include <map>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "rclcpp/rclcpp.hpp"

int main(int argc, char ** argv)
{
  if (argc < 3) {
    std::fprintf(stderr, "usage: publisher_census <seconds> <topic>=<type> ...\n");
    return 2;
  }
  rclcpp::init(1, argv);
  auto node = std::make_shared<rclcpp::Node>("topic_parity_census");
  std::mutex mutex;
  std::map<std::pair<std::string, std::string>, long> counts;
  std::vector<rclcpp::GenericSubscription::SharedPtr> subs;
  for (int i = 2; i < argc; i++) {
    std::string arg(argv[i]);
    auto eq = arg.find('=');
    std::string topic = arg.substr(0, eq), type = arg.substr(eq + 1);
    subs.push_back(node->create_generic_subscription(
      topic, type, rclcpp::QoS(100),
      [&mutex, &counts, topic](std::shared_ptr<const rclcpp::SerializedMessage>, const rclcpp::MessageInfo & info) {
        const auto & gid = info.get_rmw_message_info().publisher_gid;
        char hex[2 * RMW_GID_STORAGE_SIZE + 1];
        for (size_t b = 0; b < RMW_GID_STORAGE_SIZE; b++) {
          std::snprintf(hex + 2 * b, 3, "%02x", gid.data[b]);
        }
        std::lock_guard<std::mutex> lock(mutex);
        counts[{topic, std::string(hex)}]++;
      }));
  }
  auto end = std::chrono::steady_clock::now() + std::chrono::duration<double>(std::stod(argv[1]));
  rclcpp::executors::SingleThreadedExecutor executor;
  executor.add_node(node);
  while (rclcpp::ok() && std::chrono::steady_clock::now() < end) {
    executor.spin_some(std::chrono::milliseconds(50));
  }
  {
    std::lock_guard<std::mutex> lock(mutex);
    for (const auto & [key, n] : counts) {
      std::printf("CENSUS %s %s %ld\n", key.first.c_str(), key.second.c_str(), n);
    }
  }
  std::fflush(stdout);
  rclcpp::shutdown();
  return 0;
}
