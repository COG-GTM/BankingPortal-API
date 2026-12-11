package com.webapp.bankingportal.mapper;

import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;

import com.webapp.bankingportal.dto.RegisterUserRequest;
import com.webapp.bankingportal.dto.UpdateUserRequest;
import com.webapp.bankingportal.entity.User;

@Mapper(componentModel = "spring")
public interface UserMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "account", ignore = true)
    public User toUser(RegisterUserRequest source);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "account", ignore = true)
    public User toUser(UpdateUserRequest source);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "account", ignore = true)
    @Mapping(target = "password", ignore = true)
    public void updateUser(UpdateUserRequest source, @MappingTarget User target);
}
