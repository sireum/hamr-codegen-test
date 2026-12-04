# setup.py   in  src/isolette_py_pkg

# Content between markers will be preserved if codegen is rerun

from setuptools import find_packages, setup

package_name = 'isolette_py_pkg'

node_names = [
    'thermostat_regulate_temperature_manage_regulator_interface_mrit',
    'thermostat_regulate_temperature_manage_heat_source_mhst',
    'thermostat_regulate_temperature_manage_regulator_mode_mrmt',
    'thermostat_monitor_temperature_manage_alarm_mat',
    'thermostat_monitor_temperature_manage_monitor_interface_mmit',
    'thermostat_monitor_temperature_manage_monitor_mode_mmmt',
    'operator_interface_oip_oit',
    'temperature_sensor_cpi_thermostat',
    'heat_source_cpi_heat_controller',
]

# Additions within these tags will be preserved when re-running Codegen
# Entries the package adds to the generated ones below, e.g.
#     extra_data_files = [('share/' + package_name + '/config', ['config/params.yaml'])]
#     extra_console_scripts = ['my_tool = ' + package_name + '.user_code.my_tool:main']
# (keep the three names defined)
extra_data_files = []
extra_install_requires = []
extra_console_scripts = []
# Additions within these tags will be preserved when re-running Codegen

setup(
    name=package_name,
    version='0.0.0',
    packages=find_packages(exclude=['test']),
    data_files=[
        ('share/ament_index/resource_index/packages',
            ['resource/' + package_name]),
        ('share/' + package_name, ['package.xml']),
    ] + extra_data_files,
    install_requires=['setuptools'] + extra_install_requires,
    zip_safe=True,
    maintainer='sireum',
    maintainer_email='sireum@todo.todo',
    description='TODO: Package description',
    license='TODO: License declaration',
    tests_require=['pytest'],
    entry_points={
        'console_scripts': [
            f'{n}_exe = {package_name}.base_code.{n}_runner:main'
            for n in node_names
        ] + extra_console_scripts,
    },
)
