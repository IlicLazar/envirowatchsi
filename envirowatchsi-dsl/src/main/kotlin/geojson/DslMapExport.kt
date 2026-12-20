package geojson

import lexer.Lexer
import parser.Parser
import semantic.SemanticValidator

object DslMapExport {
    @JvmStatic
    fun convert(source: String): GeoJsonFeatureCollection {
        val program = Parser(Lexer(source).tokenize()).parse()
        SemanticValidator.validateOrThrow(program)
        return GeoJsonConverter.convert(program)
    }
}
