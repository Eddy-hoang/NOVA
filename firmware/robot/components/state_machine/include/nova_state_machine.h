#pragma once

#include <stdbool.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef enum {
    NOVA_STATE_BOOTING = 0,
    NOVA_STATE_CONNECTING,
    NOVA_STATE_IDLE,
    NOVA_STATE_LISTENING,
    NOVA_STATE_THINKING,
    NOVA_STATE_SPEAKING,
    NOVA_STATE_EXECUTING,
    NOVA_STATE_SLEEPING,
    NOVA_STATE_OFFLINE,
    NOVA_STATE_ERROR,
} nova_robot_state_t;

void nova_sm_init(void);
nova_robot_state_t nova_sm_get(void);
const char *nova_sm_name(nova_robot_state_t state);
bool nova_sm_can_transition(nova_robot_state_t from, nova_robot_state_t to);
bool nova_sm_transition(nova_robot_state_t next_state, const char *reason);

#ifdef __cplusplus
}
#endif
