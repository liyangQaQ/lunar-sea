package com.lunarsea.content.entity.converter;

import com.lunarsea.content.entity.WorkStatus;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class WorkStatusConverter implements AttributeConverter<WorkStatus, String> {

    @Override
    public String convertToDatabaseColumn(WorkStatus attribute) {
        return attribute == null ? null : attribute.slug();
    }

    @Override
    public WorkStatus convertToEntityAttribute(String dbData) {
        return WorkStatus.fromSlug(dbData).orElse(null);
    }
}
