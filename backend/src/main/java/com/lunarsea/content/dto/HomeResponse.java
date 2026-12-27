package com.lunarsea.content.dto;

import java.util.List;

public record HomeResponse(
        List<WorkCardResponse> featured,
        List<WorkCardResponse> ranking,
        List<WorkCardResponse> latest,
        List<CategoryResponse> categories
) {
}
