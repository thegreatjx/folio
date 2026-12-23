package app.folio.feature.transfer.data

import android.util.Xml
import app.folio.core.ledger.transfer.BillXmlEventHandler
import app.folio.core.ledger.transfer.BillXmlReader
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

class AndroidXmlPullReader : BillXmlReader {
    override fun parse(input: InputStream, handler: BillXmlEventHandler) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, "UTF-8")

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val count = parser.attributeCount
                    val attrs = if (count > 0) {
                        buildMap(count) {
                            for (i in 0 until count) {
                                put(parser.getAttributeName(i), parser.getAttributeValue(i))
                            }
                        }
                    } else {
                        emptyMap()
                    }
                    handler.onStartElement(parser.name.orEmpty(), attrs)
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text
                    if (!text.isNullOrEmpty()) handler.onText(text)
                }
                XmlPullParser.END_TAG -> handler.onEndElement(parser.name.orEmpty())
            }
            event = parser.next()
        }
    }
}
