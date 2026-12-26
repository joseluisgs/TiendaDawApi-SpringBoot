package dev.joseluisgs.tiendaapidaw.utils.serializers;

import org.bson.types.ObjectId;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * Deserializador Jackson 3 (Boot 4) para {@link ObjectId} de MongoDB.
 *
 * <p>En Jackson 3 los deserilizadores extienden {@link ValueDeserializer} (antes
 * {@code JsonDeserializer}), las excepciones son {@link JacksonException} (unchecked)
 * y el texto del token se lee con {@code getString()} (antes {@code getText()}).</p>
 */
public class ObjectIdDeserializer extends ValueDeserializer<ObjectId> {
    @Override
    public ObjectId deserialize(JsonParser p, DeserializationContext ctxt) throws JacksonException {
        return new ObjectId(p.getString());
    }
}
