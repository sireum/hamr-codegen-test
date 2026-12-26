// Codec model of milestone 1, step 4 (~/devel/archive/ros2-unit-testing/m1/step4/PLAN.md): the
// container codec against sergen's JSON and the exact replay of failures that depend on bits the
// JSON cannot carry. Its containers hold every construct the codec handles: each bounded base type
// (the unbounded HAMR_Base_Types::Integer is outside the C GUMBOX profile), enums,
// floats in records, arrays and arrays of records, arrays of arrays, Strings,
// Characters, an option of a record, every port kind and state variables; a thread whose
// containers are empty, one without GUMBO, and two threads whose containers have the same shape
// but whose contracts differ (a replay record must name its thread). The nan*/chars clauses are the replay cases: two
// values that differ only in bits sergen's JSON loses.
package GumboCCodec {
    private import HAMR::*;

    enum def Mode { Idle; Run; Stop; }

    part def FArr :> Array {
        part :>> Base_Type : HAMR_Base_Types::Float_32;
        attribute :>> Dimensions = 3;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    part def FArrArr :> Array {
        part :>> Base_Type : FArr;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    // (no array of enums: the SysML front end crashes on one, refined as `attribute :>> Base_Type`
    // in its type checker, as `part :>> Base_Type` in instantiation)

    part def Rec_i :> Struct {
        part f: HAMR_Base_Types::Float_32;
        part g: HAMR_Base_Types::Float_64;
        attribute mode: Mode;
        part name: HAMR_Base_Types::String;
        part c: HAMR_Base_Types::Character;
        part ok: HAMR_Base_Types::Boolean;
    }

    part def RecArr :> Array {
        part :>> Base_Type : Rec_i;
        attribute :>> Dimensions = 2;
        attribute :>> Array_Size_Kind = Array_Size_Kinds::Fixed;
    }

    part def Nest_i :> Struct {
        part rec: Rec_i;
        part recs: RecArr;
        part fs: FArr;
    }

    // C and C++ keywords as names: a record's fields, a port, a state variable (C renames each with a
    // trailing _, Slang and sergen keep the model's)
    part def Kw_i :> Struct {
        part long: HAMR_Base_Types::Integer_16;
        part register: HAMR_Base_Types::Boolean;
    }

    part def kw_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port int: DataPort { in :>> type : Kw_i; }
        language "GUMBO" /*{
            state
                switch: HAMR_Base_Types::Integer_8;
            compute
                modifies switch;
                guarantee kwKeep "keyword names":
                    switch == In(switch) & int.register == int.register;
        }*/
    }

    part def cod_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port vi8: DataPort { in :>> type : HAMR_Base_Types::Integer_8; }
        port vi16: DataPort { in :>> type : HAMR_Base_Types::Integer_16; }
        port vi32: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
        port vi64: DataPort { in :>> type : HAMR_Base_Types::Integer_64; }
        port vu8: DataPort { in :>> type : HAMR_Base_Types::Unsigned_8; }
        port vu16: DataPort { in :>> type : HAMR_Base_Types::Unsigned_16; }
        port vu32: DataPort { in :>> type : HAMR_Base_Types::Unsigned_32; }
        port vu64: DataPort { in :>> type : HAMR_Base_Types::Unsigned_64; }
        port b: DataPort { in :>> type : HAMR_Base_Types::Boolean; }
        port c: DataPort { in :>> type : HAMR_Base_Types::Character; }
        port c2: DataPort { in :>> type : HAMR_Base_Types::Character; }
        port txt: DataPort { in :>> type : HAMR_Base_Types::String; }
        port f: DataPort { in :>> type : HAMR_Base_Types::Float_32; }
        port f2: DataPort { in :>> type : HAMR_Base_Types::Float_32; }
        port g: DataPort { in :>> type : HAMR_Base_Types::Float_64; }
        port g2: DataPort { in :>> type : HAMR_Base_Types::Float_64; }
        // (no enum-typed port: the SysML front end then names Rec_i's enum attribute after the port)
        port r: DataPort { in :>> type : Rec_i; }
        port ra: DataPort { in :>> type : RecArr; }
        port fa: DataPort { in :>> type : FArr; }
        port faa: DataPort { in :>> type : FArrArr; }
        port nst: DataPort { in :>> type : Nest_i; }
        in port ev: EventPort;
        port er: EventDataPort { in :>> type : Rec_i; }
        port ef: EventDataPort { in :>> type : HAMR_Base_Types::Float_64; }
        out port oe: EventPort;
        port oer: EventDataPort { out :>> type : Rec_i; }
        port onst: DataPort { out :>> type : Nest_i; }
        port fo: DataPort { out :>> type : HAMR_Base_Types::Float_32; }
        language "GUMBO" /*{
            state
                cnt: HAMR_Base_Types::Integer_32;
                sr: Rec_i;
                sfa: FArr;
            // the replay shapes of the envelope: IEP-Post (post only), CEP-Pre (pre only), CEP-Post
            initialize
                modifies cnt, sr, sfa;
                guarantee initNan "two floats of a state variable, at initialization":
                    sfa#(0) == sfa#(1);
            compute
                modifies cnt, sr, sfa;
                assume preNan "two Float_64s in records, before the dispatch":
                    r.g == nst.rec.g;
                // == on floats and Characters compares bits: each clause is false on two values
                // that differ only in bits sergen's JSON writes alike
                guarantee nanTop "two Float_32 ports":
                    f == f2;
                guarantee nanTop64 "two Float_64 ports":
                    g == g2;
                guarantee nanRec "a float in a record and one in a nested record":
                    r.f == nst.rec.f;
                guarantee nanRecArr "floats in an array of records":
                    ra#(0).g == ra#(1).g;
                guarantee nanArr "floats in an array":
                    fa#(0) == fa#(1);
                guarantee nanArrArr "floats in an array of arrays":
                    faa#(0)#(2) == faa#(1)#(2);
                guarantee nanEvent "a float in an event's record":
                    HasEvent(er) implies (er.f == r.f);
                guarantee nanPost "a float sent and a state variable":
                    fo == sfa#(0);
                guarantee chars "two Character ports":
                    c == c2;
                guarantee charRec "a Character in a record":
                    r.c == sr.c;
                guarantee counts "cnt counts":
                    cnt == In(cnt) + 1 [i32];
        }*/
    }

    // containers with no fields: a thread with GUMBO but no ports and no state
    part def empty_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        language "GUMBO" /*{
            compute
                guarantee trivially "nothing to read":
                    true;
        }*/
    }

    // a thread without GUMBO: arsit containers, no C ones
    part def plain_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port x: DataPort { in :>> type : HAMR_Base_Types::Integer_32; }
    }

    // two threads whose containers have the same shape (same port names and types) but whose
    // contracts differ: a replay record of one must be rejected by the other, since a payload
    // without type tags (CBOR) would decode under either
    part def twin_a_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port x: DataPort { in :>> type : HAMR_Base_Types::Float_32; }
        port y: DataPort { in :>> type : HAMR_Base_Types::Float_32; }
        language "GUMBO" /*{
            compute
                guarantee twinEq "x and y are equal":
                    x == y;
        }*/
    }

    part def twin_b_t :> Thread {
        attribute :>> Dispatch_Protocol = Periodic;
        attribute :>> Period = 1[s];
        port x: DataPort { in :>> type : HAMR_Base_Types::Float_32; }
        port y: DataPort { in :>> type : HAMR_Base_Types::Float_32; }
        language "GUMBO" /*{
            compute
                guarantee twinLe "x is at most y":
                    x <= y;
        }*/
    }

    part def cod_p :> Process {
        part t: cod_t;
        attribute :>> Domain = 2;
    }

    part def empty_p :> Process {
        part t: empty_t;
        attribute :>> Domain = 3;
    }

    part def plain_p :> Process {
        part t: plain_t;
        attribute :>> Domain = 4;
    }

    part def kw_p :> Process {
        part t: kw_t;
        attribute :>> Domain = 7;
    }

    part def twin_a_p :> Process {
        part t: twin_a_t;
        attribute :>> Domain = 5;
    }

    part def twin_b_p :> Process {
        part t: twin_b_t;
        attribute :>> Domain = 6;
    }

    part def proc_impl :> Processor {
        attribute :>> Frame_Period = 1000[ms];
        attribute :>> Clock_Period = 2[ms];
    }

    part def top_impl :> System {
        part proc: proc_impl;
        part cp: cod_p;
        part ep: empty_p;
        part pp: plain_p;
        part ta: twin_a_p;
        part tb: twin_b_p;
        part kp: kw_p;
        allocation b0: Deployment_Properties::Actual_Processor_Binding
            allocate cp to proc;
        allocation b1: Deployment_Properties::Actual_Processor_Binding
            allocate ep to proc;
        allocation b2: Deployment_Properties::Actual_Processor_Binding
            allocate pp to proc;
        allocation b3: Deployment_Properties::Actual_Processor_Binding
            allocate ta to proc;
        allocation b4: Deployment_Properties::Actual_Processor_Binding
            allocate tb to proc;
        allocation b5: Deployment_Properties::Actual_Processor_Binding
            allocate kp to proc;
    }
}
