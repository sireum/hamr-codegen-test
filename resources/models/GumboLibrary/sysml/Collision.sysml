// Two libraries with a function named f each: a call of the other library's f must reach it,
// not its own (GumboRustLibraryExec), and a result name must avoid every parameter name.
package Foreign {
  language "GUMBO" /*{
    library
      functions
        // arithmetic that is safe only under its guard, which short-circuits
        def f(x: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean := x < 2147483647[s32] implies x + 1[s32] > x;
  }*/
}
package Local {
  language "GUMBO" /*{
    library
      functions
        def f(x: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean := true;
        // calls Foreign's f, not Local's
        def callForeign(x: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean := Foreign::GUMBO__Library::f(x);
        // calls Local's own f
        def callLocal(x: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean := f(x);
        // parameters named res and res_: the result must be named neither
        def resultNames(res: HAMR_Base_Types::Integer_32, res_: HAMR_Base_Types::Integer_32): HAMR_Base_Types::Boolean := true;
  }*/
}
