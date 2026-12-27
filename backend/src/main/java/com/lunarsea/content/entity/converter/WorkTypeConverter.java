package com.lunarsea.content.entity.converter;

import com.lunarsea.content.entity.WorkType;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class WorkTypeConverter implements AttributeConverter<WorkType, String> {

    @Override
    public String convertToDatabaseColumn(WorkType attribute) {
        return attribute == null ? null : attribute.slug();
    }

    @Override
    public WorkType convertToEntityAttribute(String dbData) {
        return WorkType.fromSlug(dbData).orElse(null);
    }
}
