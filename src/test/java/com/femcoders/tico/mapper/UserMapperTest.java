package com.femcoders.tico.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.femcoders.tico.dto.request.UpdateUserRequest;
import com.femcoders.tico.dto.response.UserResponse;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;

class UserMapperTest {

    private final UserMapperImpl userMapper = new UserMapperImpl();

    @Test
    void toResponseDTO_exposesDeactivatedAndIsActiveSeparately() {
        User user = new User();
        user.setName("Ana");
        user.setEmail("ana@tico.com");
        user.setIsActive(true);
        user.setDeactivated(true);

        UserResponse response = userMapper.toResponseDTO(user);

        assertTrue(response.deactivated());
        assertTrue(response.isActive());
    }

    @Test
    void updateEntity_doesNotChangeDeactivated() {
        User user = new User();
        user.setDeactivated(true);

        userMapper.updateEntity(new UpdateUserRequest("Ana Nueva", "ana@tico.com", Set.of(UserRole.EMPLOYEE)), user);

        assertTrue(user.getDeactivated());
        assertEquals("Ana Nueva", user.getName());
        assertFalse(new User().getDeactivated());
    }
}
