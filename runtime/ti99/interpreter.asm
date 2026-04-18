       DEF  VMRT_START

FC_SYS_PTR          EQU  >2000
VM_MODULE_BASE      EQU  >C000

HDR_FUNCTION_COUNT  EQU  >0008
HDR_IMPORT_COUNT    EQU  >000A
HDR_GLOBAL_COUNT    EQU  >000C
HDR_CODE_SIZE       EQU  >0010
HDR_LITERAL_SIZE    EQU  >0014
HDR_GLOBAL_DATA     EQU  >0018
HDR_FUNCTION_TABLE  EQU  >001C
HDR_IMPORT_TABLE    EQU  >0020
HDR_GLOBAL_TABLE    EQU  >0024
HDR_CODE_OFFSET     EQU  >0028
HDR_LITERAL_OFFSET  EQU  >002C
HDR_ENTRY_FUNCTION  EQU  >0030

FNT_ID              EQU  >0000
FNT_FLAGS           EQU  >0002
FNT_PARAM_COUNT     EQU  >0004
FNT_LOCAL_COUNT     EQU  >0006
FNT_STACK_MAX       EQU  >0008
FNT_RETURN_TYPE     EQU  >000A
FNT_CODE_OFFSET     EQU  >000C

IMT_ID              EQU  >0000
IMT_ORDINAL         EQU  >0002
IMT_PARAM_COUNT     EQU  >0004
IMT_RETURN_TYPE     EQU  >0006

GLB_ID              EQU  >0000
GLB_TYPE            EQU  >0002
GLB_FLAGS           EQU  >0004
GLB_DIMS            EQU  >0006
GLB_DATA_OFFSET     EQU  >0008
GLB_STORAGE_SIZE    EQU  >000C
GLB_NAME_OFFSET     EQU  >0010
GLB_INIT_SIZE       EQU  >0014
GLB_FIXED_SIZE      EQU  >0018

FRAME_PREV          EQU  >0000
FRAME_RET_IP        EQU  >0002
FRAME_PREV_META     EQU  >0004
FRAME_SLOTS         EQU  >0006

OP_NOP              EQU  >0000
OP_PUSH_I16         EQU  >0001
OP_PUSH_TRUE        EQU  >0003
OP_PUSH_FALSE       EQU  >0004
OP_PUSH_NULL        EQU  >0005
OP_LOAD_LOCAL       EQU  >0010
OP_STORE_LOCAL      EQU  >0011
OP_LOAD_ARG         EQU  >0012
OP_STORE_ARG        EQU  >0013
OP_ADDR_LOCAL       EQU  >0014
OP_ADDR_ARG         EQU  >0015
OP_LOAD_GLOBAL_I16  EQU  >0020
OP_STORE_GLOBAL_I16 EQU  >0021
OP_LOAD_GLOBAL_U8   EQU  >0022
OP_STORE_GLOBAL_U8  EQU  >0023
OP_ADDR_GLOBAL      EQU  >0024
OP_ADDR_LITERAL     EQU  >0028
OP_LOAD_I16         EQU  >0030
OP_STORE_I16        EQU  >0031
OP_LOAD_U8          EQU  >0032
OP_STORE_U8         EQU  >0033
OP_POP              EQU  >0040
OP_DUP              EQU  >0041
OP_SWAP             EQU  >0042
OP_ADD_I16          EQU  >0050
OP_SUB_I16          EQU  >0051
OP_MUL_I16          EQU  >0052
OP_DIV_I16          EQU  >0053
OP_MOD_I16          EQU  >0054
OP_NEG_I16          EQU  >0055
OP_NOT              EQU  >0060
OP_EQ_I16           EQU  >0061
OP_NE_I16           EQU  >0062
OP_LT_I16           EQU  >0063
OP_LE_I16           EQU  >0064
OP_GT_I16           EQU  >0065
OP_GE_I16           EQU  >0066
OP_JMP              EQU  >0070
OP_JZ               EQU  >0071
OP_JNZ              EQU  >0072
OP_CALL             EQU  >0080
OP_CALL_IMPORT      EQU  >0081
OP_RET              EQU  >0082
OP_RET_VAL          EQU  >0083
OP_ADD_PTR_I16      EQU  >0090
OP_INDEX_ADDR       EQU  >0091
OP_HALT             EQU  >00AF

ERR_UNSUPPORTED     EQU  >7000
ERR_STACK           EQU  >7001
ERR_GLOBALS         EQU  >7002
ERR_IMPORT_ARGS     EQU  >7003

GLOBAL_DATA_SIZE    EQU  >0800
FRAME_STACK_SIZE    EQU  >0400
EVAL_STACK_SIZE     EQU  >0400

VMRT_START
       MOV  R1,@CMD_ARGS
       BL   @VM_INIT
       BL   @VM_ZERO_GLOBALS
       BL   @VM_CALL_ENTRY
       BL   @VM_LOOP
       MOV  @RESULT,R1
       B    *R11

VM_INIT
       LI   R0,VM_MODULE_BASE+HDR_FUNCTION_TABLE
       BL   @READU32L
       AI   R1,VM_MODULE_BASE
       MOV  R1,@FUNCTION_TABLE_PTR

       LI   R0,VM_MODULE_BASE+HDR_IMPORT_TABLE
       BL   @READU32L
       AI   R1,VM_MODULE_BASE
       MOV  R1,@IMPORT_TABLE_PTR

       LI   R0,VM_MODULE_BASE+HDR_GLOBAL_TABLE
       BL   @READU32L
       AI   R1,VM_MODULE_BASE
       MOV  R1,@GLOBAL_TABLE_PTR

       LI   R0,VM_MODULE_BASE+HDR_CODE_OFFSET
       BL   @READU32L
       AI   R1,VM_MODULE_BASE
       MOV  R1,@CODE_BASE_PTR

       LI   R0,VM_MODULE_BASE+HDR_LITERAL_OFFSET
       BL   @READU32L
       AI   R1,VM_MODULE_BASE
       MOV  R1,@LITERAL_BASE_PTR

       LI   R0,VM_MODULE_BASE+HDR_ENTRY_FUNCTION
       BL   @READU16L
       MOV  R1,@ENTRY_FUNCTION_ID

       LI   R0,VM_MODULE_BASE+HDR_GLOBAL_COUNT
       BL   @READU16L
       MOV  R1,@GLOBAL_COUNT

       LI   R0,VM_MODULE_BASE+HDR_GLOBAL_DATA
       BL   @READU32L
       MOV  R1,@GLOBAL_DATA_LENGTH
       CI   R1,GLOBAL_DATA_SIZE
       JLE  VM_INIT_OK
       LI   R1,ERR_GLOBALS
       BL   @SET_RESULT_AND_STOP
VM_INIT_OK
       LI   R1,FRAME_STACK
       MOV  R1,@FRAME_TOP
       LI   R1,EVAL_STACK
       MOV  R1,@EVAL_SP
       CLR  @CURRENT_FRAME
       CLR  @CURRENT_META
       CLR  @CURRENT_IP
       CLR  @RESULT
       B    *R11

VM_ZERO_GLOBALS
       LI   R0,GLOBAL_DATA
       MOV  @GLOBAL_DATA_LENGTH,R1
       SRL  R1,1
       JEQ  VM_ZERO_ODD
VM_ZERO_LOOP
       CLR  *R0+
       DEC  R1
       JNE  VM_ZERO_LOOP
VM_ZERO_ODD
       MOV  @GLOBAL_DATA_LENGTH,R1
       ANDI R1,>0001
       JEQ  VM_ZERO_DONE
       CLR  R2
       MOVB R2,*R0
VM_ZERO_DONE
       B    *R11

VM_CALL_ENTRY
       MOV  @ENTRY_FUNCTION_ID,R1
       BL   @GET_FUNCTION_META
       MOV  R3,R0
       LI   R4,FNT_PARAM_COUNT
       BL   @READ_META_U16
       MOV  R1,R4
       JEQ  VM_CALL_ENTRY_BUILD
       MOV  @CMD_ARGS,R1
       BL   @PUSH_R1
       DEC  R4
VM_CALL_ENTRY_ZERO
       JEQ  VM_CALL_ENTRY_BUILD
       CLR  R1
       BL   @PUSH_R1
       DEC  R4
       B    @VM_CALL_ENTRY_ZERO
VM_CALL_ENTRY_BUILD
       MOV  @ENTRY_FUNCTION_ID,R1
       LI   R2,0
       BL   @CALL_FUNCTION_ID
       B    *R11

VM_LOOP
       MOV  @CURRENT_IP,R0
       JNE  VM_LOOP_FETCH
       B    *R11
VM_LOOP_FETCH
       BL   @FETCHU8
       MOV  R1,R8
       LI   R9,DISPATCH_TABLE
VM_DISPATCH_NEXT
       MOV  *R9+,R0
       CI   R0,>FFFF
       JEQ  VM_DISPATCH_MISS
       C    R0,R8
       JNE  VM_DISPATCH_SKIP
       MOV  *R9,R0
       B    *R0
VM_DISPATCH_SKIP
       AI   R9,2
       B    @VM_DISPATCH_NEXT
VM_DISPATCH_MISS
       MOV  R8,R1
       AI   R1,ERR_UNSUPPORTED
       BL   @SET_RESULT_AND_STOP
       B    @VM_LOOP

DO_NOP
       B    @VM_LOOP
DO_PUSH_I16
       BL   @FETCHU16
       BL   @PUSH_R1
       B    @VM_LOOP
DO_PUSH_TRUE
       LI   R1,1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_PUSH_FALSE
DO_PUSH_NULL
       CLR  R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_LOAD_LOCAL
       BL   @FETCHU8
       BL   @GET_LOCAL_ADDR
       MOV  *R2,R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_STORE_LOCAL
       BL   @FETCHU8
       MOV  R1,R7
       BL   @POP_R1
       MOV  R7,R1
       BL   @GET_LOCAL_ADDR
       MOV  R6,*R2
       B    @VM_LOOP
DO_LOAD_ARG
       BL   @FETCHU8
       BL   @GET_ARG_ADDR
       MOV  *R2,R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_STORE_ARG
       BL   @FETCHU8
       MOV  R1,R7
       BL   @POP_R1
       MOV  R7,R1
       BL   @GET_ARG_ADDR
       MOV  R6,*R2
       B    @VM_LOOP
DO_ADDR_LOCAL
       BL   @FETCHU8
       BL   @GET_LOCAL_ADDR
       MOV  R2,R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_ADDR_ARG
       BL   @FETCHU8
       BL   @GET_ARG_ADDR
       MOV  R2,R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_LOAD_GLOBAL_I16
       BL   @FETCHU16
       LI   R2,GLOBAL_DATA
       A    R1,R2
       MOV  *R2,R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_STORE_GLOBAL_I16
       BL   @FETCHU16
       MOV  R1,R7
       BL   @POP_R1
       LI   R2,GLOBAL_DATA
       A    R7,R2
       MOV  R6,*R2
       B    @VM_LOOP
DO_LOAD_GLOBAL_U8
       BL   @FETCHU16
       LI   R2,GLOBAL_DATA
       A    R1,R2
       CLR  R1
       MOVB *R2,R1
       SRL  R1,8
       BL   @PUSH_R1
       B    @VM_LOOP
DO_STORE_GLOBAL_U8
       BL   @FETCHU16
       MOV  R1,R7
       BL   @POP_R1
       LI   R2,GLOBAL_DATA
       A    R7,R2
       SWPB R6
       MOVB R6,*R2
       B    @VM_LOOP
DO_ADDR_GLOBAL
       BL   @FETCHU16
       LI   R2,GLOBAL_DATA
       A    R1,R2
       MOV  R2,R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_ADDR_LITERAL
       BL   @FETCHU32
       MOV  @LITERAL_BASE_PTR,R2
       A    R1,R2
       MOV  R2,R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_LOAD_I16
       BL   @POP_R1
       MOV  R6,R2
       MOV  *R2,R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_STORE_I16
       BL   @POP_R1
       MOV  R6,R5
       BL   @POP_R1
       MOV  R6,R2
       MOV  R5,*R2
       B    @VM_LOOP
DO_LOAD_U8
       BL   @POP_R1
       MOV  R6,R2
       CLR  R1
       MOVB *R2,R1
       SRL  R1,8
       BL   @PUSH_R1
       B    @VM_LOOP
DO_STORE_U8
       BL   @POP_R1
       MOV  R6,R5
       BL   @POP_R1
       MOV  R6,R2
       SWPB R5
       MOVB R5,*R2
       B    @VM_LOOP
DO_POP
       BL   @DROP_TOP
       B    @VM_LOOP
DO_SWAP
       BL   @POP_R1
       MOV  R6,R5
       BL   @POP_R1
       MOV  R6,R1
       BL   @PUSH_R1
       MOV  R5,R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_ADD_I16
       BL   @POP_R1
       MOV  R6,R5
       BL   @POP_R1
       A    R5,R6
       MOV  R6,R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_SUB_I16
       BL   @POP_R1
       MOV  R6,R5
       BL   @POP_R1
       S    R5,R6
       MOV  R6,R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_NEG_I16
       BL   @POP_R1
       MOV  R6,R1
       NEG  R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_NOT
       BL   @POP_R1
       MOV  R6,R1
       JEQ  DO_NOT_TRUE
       CLR  R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_NOT_TRUE
       LI   R1,1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_EQ_I16
       BL   @CMP_EQ
       B    @VM_LOOP
DO_NE_I16
       BL   @CMP_NE
       B    @VM_LOOP
DO_LT_I16
       BL   @CMP_LT
       B    @VM_LOOP
DO_LE_I16
       BL   @CMP_LE
       B    @VM_LOOP
DO_GT_I16
       BL   @CMP_GT
       B    @VM_LOOP
DO_GE_I16
       BL   @CMP_GE
       B    @VM_LOOP
DO_JMP
       BL   @FETCHU16
       MOV  @CURRENT_IP,R2
       A    R1,R2
       MOV  R2,@CURRENT_IP
       B    @VM_LOOP
DO_JZ
       BL   @FETCHU16
       MOV  R1,R7
       BL   @POP_R1
       MOV  R6,R1
       JNE  DO_JZ_SKIP
       MOV  @CURRENT_IP,R2
       A    R7,R2
       MOV  R2,@CURRENT_IP
DO_JZ_SKIP
       B    @VM_LOOP
DO_JNZ
       BL   @FETCHU16
       MOV  R1,R7
       BL   @POP_R1
       MOV  R6,R1
       JEQ  DO_JNZ_SKIP
       MOV  @CURRENT_IP,R2
       A    R7,R2
       MOV  R2,@CURRENT_IP
DO_JNZ_SKIP
       B    @VM_LOOP
DO_CALL
       BL   @FETCHU16
       MOV  R1,R7
       BL   @FETCHU8
       MOV  R1,R2
       MOV  R7,R1
       BL   @CALL_FUNCTION_ID
       B    @VM_LOOP
DO_CALL_IMPORT
       BL   @FETCHU16
       MOV  R1,R7
       BL   @FETCHU8
       MOV  R1,R2
       MOV  R7,R1
       BL   @CALL_IMPORT_ID
       B    @VM_LOOP
DO_RET
       CLR  R1
       BL   @RETURN_FROM_CALL
       B    @VM_LOOP
DO_RET_VAL
       BL   @POP_R1
       MOV  R6,R1
       BL   @RETURN_FROM_CALL
       B    @VM_LOOP
DO_INDEX_ADDR
       BL   @FETCHU8
       MOV  R1,R7
       BL   @POP_R1
       MOV  R6,R5
       BL   @POP_R1
       MOV  R6,R2
       CI   R7,1
       JEQ  INDEX_ADDR_GO
       CI   R7,2
       JEQ  INDEX_SCALE_2
       CI   R7,4
       JEQ  INDEX_SCALE_4
       B    @INDEX_ADDR_GO
INDEX_SCALE_2
       A    R5,R5
       B    @INDEX_ADDR_GO
INDEX_SCALE_4
       SLA  R5,2
INDEX_ADDR_GO
       A    R5,R2
       MOV  R2,R1
       BL   @PUSH_R1
       B    @VM_LOOP
DO_HALT
       CLR  @CURRENT_IP
       B    @VM_LOOP

CALL_FUNCTION_ID
       MOV  R2,R7
       BL   @GET_FUNCTION_META
        MOV  R7,R2
       MOV  R3,R4
       BL   @CALL_FUNCTION_META
       B    *R11

CALL_FUNCTION_META
       MOV  @FRAME_TOP,R5
       MOV  R5,R10
       MOV  @CURRENT_FRAME,*R5
       MOV  @CURRENT_IP,@2(R5)
       MOV  @CURRENT_META,@4(R5)

       MOV  R4,R0
       LI   R6,FNT_PARAM_COUNT
       BL   @READ_META_U16
       MOV  R1,R7

       MOV  @EVAL_SP,R8
       MOV  R2,R9
       SLA  R9,1
       S    R9,R8

       AI   R5,FRAME_SLOTS
CALL_ARG_COPY
       MOV  R2,R0
       JEQ  CALL_ZERO_LOCALS
       MOV  *R8+,*R5+
       DEC  R2
       B    @CALL_ARG_COPY

CALL_ZERO_LOCALS
       MOV  R4,R0
       LI   R6,FNT_LOCAL_COUNT
       BL   @READ_META_U16
       MOV  R1,R2
CALL_ZERO_LOOP
       JEQ  CALL_FRAME_READY
       CLR  *R5+
       DEC  R2
       B    @CALL_ZERO_LOOP

CALL_FRAME_READY
       MOV  R5,@FRAME_TOP
        MOV  @EVAL_SP,R8
        MOV  R9,R2
        SLA  R2,1
        S    R2,R8
        MOV  R8,@EVAL_SP

       MOV  R4,@CURRENT_META
       MOV  R10,@CURRENT_FRAME

       MOV  R4,R0
       LI   R6,FNT_CODE_OFFSET
       BL   @READ_META_U32
       MOV  @CODE_BASE_PTR,R2
       A    R1,R2
       MOV  R2,@CURRENT_IP
       B    *R11

RETURN_FROM_CALL
       MOV  R1,R5
       MOV  @CURRENT_FRAME,R4
       MOV  *R4,R2
       MOV  @2(R4),R3
       MOV  @4(R4),R6
       MOV  R4,@FRAME_TOP
       MOV  R2,@CURRENT_FRAME
       MOV  R6,@CURRENT_META
       MOV  R3,@CURRENT_IP
       MOV  R2,R0
       JEQ  RETURN_ROOT
       MOV  R5,R1
       BL   @PUSH_R1
       B    *R11
RETURN_ROOT
       MOV  R5,@RESULT
       CLR  @CURRENT_IP
       B    *R11

CALL_IMPORT_ID
       CI   R2,4
       JLE  CALL_IMPORT_OK
       LI   R1,ERR_IMPORT_ARGS
       BL   @SET_RESULT_AND_STOP
       B    *R11
CALL_IMPORT_OK
       MOV  R2,R7
       BL   @GET_IMPORT_META
       MOV  R3,R4
       MOV  R4,@TEMP_META

       MOV  @EVAL_SP,R8
       CI   R7,4
       JNE  CALL_IMPORT_LT4
       MOV  @-8(R8),R1
       MOV  @-6(R8),R2
       MOV  @-4(R8),R3
       MOV  @-2(R8),R4
       B    @CALL_IMPORT_DROP
CALL_IMPORT_LT4
       CI   R7,3
       JNE  CALL_IMPORT_LT3
       MOV  @-6(R8),R1
       MOV  @-4(R8),R2
       MOV  @-2(R8),R3
       B    @CALL_IMPORT_DROP
CALL_IMPORT_LT3
       CI   R7,2
       JNE  CALL_IMPORT_LT2
       MOV  @-4(R8),R1
       MOV  @-2(R8),R2
       B    @CALL_IMPORT_DROP
CALL_IMPORT_LT2
       CI   R7,1
       JNE  CALL_IMPORT_DROP
       MOV  @-2(R8),R1

CALL_IMPORT_DROP
       MOV  @EVAL_SP,R8
       MOV  R7,R9
       SLA  R9,1
       S    R9,R8
       MOV  R8,@EVAL_SP

       MOV  @TEMP_META,R0
       LI   R6,IMT_ORDINAL
       BL   @READ_META_U16
       MOV  R1,R0
       MOV  @FC_SYS_PTR,R10
       BL   *R10

       MOV  @TEMP_META,R0
       LI   R6,IMT_RETURN_TYPE
       BL   @READ_META_U16
       JEQ  CALL_IMPORT_DONE
       BL   @PUSH_R1
CALL_IMPORT_DONE
       B    *R11

GET_FUNCTION_META
       MOV  @FUNCTION_TABLE_PTR,R3
       MOV  R1,R2
       SLA  R2,4
       MOV  R1,R4
       SLA  R4,2
       A    R4,R2
       A    R2,R3
       B    *R11

GET_IMPORT_META
       MOV  @IMPORT_TABLE_PTR,R3
       MOV  R1,R2
       SLA  R2,3
       MOV  R1,R4
       SLA  R4,2
       A    R4,R2
       A    R2,R3
       B    *R11

GET_ARG_ADDR
       MOV  @CURRENT_FRAME,R2
       AI   R2,FRAME_SLOTS
       SLA  R1,1
       A    R1,R2
       B    *R11

GET_LOCAL_ADDR
       MOV  @CURRENT_FRAME,R2
       AI   R2,FRAME_SLOTS
       MOV  R1,R7
       MOV  @CURRENT_META,R0
       LI   R6,FNT_PARAM_COUNT
       BL   @READ_META_U16
       SLA  R1,1
       A    R1,R2
       MOV  R7,R1
       SLA  R1,1
        A    R1,R2
        B    *R11

READ_META_U16
       A    R6,R0
       BL   @READU16L
       B    *R11

READ_META_U32
       A    R6,R0
       BL   @READU32L
       B    *R11

FETCHU8
       MOV  @CURRENT_IP,R0
       BL   @READU8
       MOV  R0,@CURRENT_IP
       B    *R11

FETCHU16
       MOV  @CURRENT_IP,R0
       BL   @READU16L
       MOV  R0,@CURRENT_IP
       B    *R11

FETCHU32
       MOV  @CURRENT_IP,R0
       BL   @READU32L
       MOV  R0,@CURRENT_IP
       B    *R11

READU8
       CLR  R1
       MOVB *R0+,R1
       SRL  R1,8
       B    *R11

READU16L
       CLR  R1
       CLR  R2
       MOVB *R0+,R1
       MOVB *R0+,R2
       SRL  R1,8
       A    R2,R1
       B    *R11

READU32L
       BL   @READU16L
       AI   R0,2
       B    *R11

PUSH_R1
       MOV  @EVAL_SP,R2
       MOV  R1,*R2+
       MOV  R2,@EVAL_SP
       B    *R11

POP_R1
       MOV  @EVAL_SP,R2
       CI   R2,EVAL_STACK
       JNE  POP_OK
       LI   R1,ERR_STACK
       BL   @SET_RESULT_AND_STOP
       CLR  R6
       B    *R11
POP_OK
       AI   R2,-2
       MOV  *R2,R6
       MOV  R2,@EVAL_SP
       B    *R11

DROP_TOP
       MOV  @EVAL_SP,R2
       CI   R2,EVAL_STACK
       JNE  DROP_OK
       LI   R1,ERR_STACK
       BL   @SET_RESULT_AND_STOP
       B    *R11
DROP_OK
       AI   R2,-2
       MOV  R2,@EVAL_SP
       B    *R11

CMP_EQ
       BL   @CMP_POP_TWO
       C    R7,R6
       JEQ  CMP_TRUE
       CLR  R1
       BL   @PUSH_R1
       B    *R11
CMP_TRUE
       LI   R1,1
       BL   @PUSH_R1
       B    *R11

CMP_NE
       BL   @CMP_POP_TWO
       C    R7,R6
       JNE  CMP_TRUE
       CLR  R1
       BL   @PUSH_R1
       B    *R11

CMP_LT
       BL   @CMP_POP_TWO
       C    R7,R6
       JLT  CMP_TRUE
       CLR  R1
       BL   @PUSH_R1
       B    *R11

CMP_LE
       BL   @CMP_POP_TWO
       C    R7,R6
       JLE  CMP_TRUE
       CLR  R1
       BL   @PUSH_R1
       B    *R11

CMP_GT
       BL   @CMP_POP_TWO
       C    R7,R6
       JGT  CMP_TRUE
       CLR  R1
       BL   @PUSH_R1
       B    *R11

CMP_GE
       BL   @CMP_POP_TWO
       C    R7,R6
       JLT  CMP_FALSE
       LI   R1,1
       BL   @PUSH_R1
       B    *R11
CMP_FALSE
       CLR  R1
       BL   @PUSH_R1
       B    *R11

CMP_POP_TWO
       BL   @POP_R1
       MOV  R6,R7
       BL   @POP_R1
       B    *R11

SET_RESULT_AND_STOP
       MOV  R1,@RESULT
       CLR  @CURRENT_IP
       B    *R11

       EVEN
DISPATCH_TABLE
       DATA OP_NOP,DO_NOP
       DATA OP_PUSH_I16,DO_PUSH_I16
       DATA OP_PUSH_TRUE,DO_PUSH_TRUE
       DATA OP_PUSH_FALSE,DO_PUSH_FALSE
       DATA OP_PUSH_NULL,DO_PUSH_NULL
       DATA OP_LOAD_LOCAL,DO_LOAD_LOCAL
       DATA OP_STORE_LOCAL,DO_STORE_LOCAL
       DATA OP_LOAD_ARG,DO_LOAD_ARG
       DATA OP_STORE_ARG,DO_STORE_ARG
       DATA OP_ADDR_LOCAL,DO_ADDR_LOCAL
       DATA OP_ADDR_ARG,DO_ADDR_ARG
       DATA OP_LOAD_GLOBAL_I16,DO_LOAD_GLOBAL_I16
       DATA OP_STORE_GLOBAL_I16,DO_STORE_GLOBAL_I16
       DATA OP_LOAD_GLOBAL_U8,DO_LOAD_GLOBAL_U8
       DATA OP_STORE_GLOBAL_U8,DO_STORE_GLOBAL_U8
       DATA OP_ADDR_GLOBAL,DO_ADDR_GLOBAL
       DATA OP_ADDR_LITERAL,DO_ADDR_LITERAL
       DATA OP_LOAD_I16,DO_LOAD_I16
       DATA OP_STORE_I16,DO_STORE_I16
       DATA OP_LOAD_U8,DO_LOAD_U8
       DATA OP_STORE_U8,DO_STORE_U8
       DATA OP_POP,DO_POP
       DATA OP_SWAP,DO_SWAP
       DATA OP_ADD_I16,DO_ADD_I16
       DATA OP_SUB_I16,DO_SUB_I16
       DATA OP_NEG_I16,DO_NEG_I16
       DATA OP_NOT,DO_NOT
       DATA OP_EQ_I16,DO_EQ_I16
       DATA OP_NE_I16,DO_NE_I16
       DATA OP_LT_I16,DO_LT_I16
       DATA OP_LE_I16,DO_LE_I16
       DATA OP_GT_I16,DO_GT_I16
       DATA OP_GE_I16,DO_GE_I16
       DATA OP_JMP,DO_JMP
       DATA OP_JZ,DO_JZ
       DATA OP_JNZ,DO_JNZ
       DATA OP_CALL,DO_CALL
       DATA OP_CALL_IMPORT,DO_CALL_IMPORT
       DATA OP_RET,DO_RET
       DATA OP_RET_VAL,DO_RET_VAL
       DATA OP_INDEX_ADDR,DO_INDEX_ADDR
       DATA OP_HALT,DO_HALT
       DATA >FFFF,0

       EVEN
FUNCTION_TABLE_PTR  DATA 0
IMPORT_TABLE_PTR    DATA 0
GLOBAL_TABLE_PTR    DATA 0
CODE_BASE_PTR       DATA 0
LITERAL_BASE_PTR    DATA 0
ENTRY_FUNCTION_ID   DATA 0
GLOBAL_COUNT        DATA 0
GLOBAL_DATA_LENGTH  DATA 0
CURRENT_FRAME       DATA 0
CURRENT_META        DATA 0
CURRENT_IP          DATA 0
FRAME_TOP           DATA 0
EVAL_SP             DATA 0
CMD_ARGS            DATA 0
RESULT              DATA 0
TEMP_META           DATA 0

GLOBAL_DATA         BSS  GLOBAL_DATA_SIZE
FRAME_STACK         BSS  FRAME_STACK_SIZE
EVAL_STACK          BSS  EVAL_STACK_SIZE

       END  VMRT_START
