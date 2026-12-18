package com.fintech.authentificationservice.mapper;

import com.fintech.authentificationservice.domain.User;
import com.fintech.authentificationservice.dto.UserResponse;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface UserMapper {
    UserResponse toResponse(User user);
}