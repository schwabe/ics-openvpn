/*
 * Copyright (c) 2012-2017 Arne Schwabe
 * Distributed under the GNU GPL v2 with additional terms. For full terms see the file doc/LICENSE.txt
 */
package de.blinkt.openvpn.fragments

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.ListView
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.AxisBase
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.data.LineDataSet.*
import com.github.mikephil.charting.formatter.IAxisValueFormatter
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet
import de.blinkt.openvpn.R
import de.blinkt.openvpn.core.OpenVPNManagement
import de.blinkt.openvpn.core.OpenVPNService
import de.blinkt.openvpn.core.TrafficHistory
import de.blinkt.openvpn.core.TrafficHistory.TrafficDatapoint
import de.blinkt.openvpn.core.VpnStatus
import de.blinkt.openvpn.core.VpnStatus.ByteCountListener
import java.util.LinkedList
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * Created by arne on 19.05.17.
 */
class GraphFragment : Fragment(), ByteCountListener {
    private lateinit var mListView: ListView

    private lateinit var mChartAdapter: ChartDataAdapter
    private var mColourIn = 0
    private var mColourOut = 0
    private var mColourPoint = 0
    private var mTextColour = 0

    private var firstTs: Long = 0
    private lateinit var mSpeedStatus: TextView
    private var mLogScale = false

    private lateinit var mHandler: Handler


    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        mHandler = Handler(Looper.getMainLooper())

        val v = inflater.inflate(R.layout.graph, container, false)
        mListView = v.findViewById<ListView>(R.id.graph_listview)
        mSpeedStatus = v.findViewById<TextView>(R.id.speedStatus)
        val logScaleView = v.findViewById<CheckBox>(R.id.useLogScale)
        mLogScale =
            getActivity()!!.getPreferences(Context.MODE_PRIVATE).getBoolean(PREF_USE_LOG, false)
        logScaleView.setChecked(mLogScale)

        val charts: MutableList<Int?> = LinkedList<Int?>()
        charts.add(TIME_PERIOD_SECDONS)
        charts.add(TIME_PERIOD_MINUTES)
        charts.add(TIME_PERIOD_HOURS)

        mChartAdapter = ChartDataAdapter(requireContext(), charts)
        mListView.setAdapter(mChartAdapter)

        mColourIn = getActivity()!!.getResources().getColor(R.color.dataIn)
        mColourOut = getActivity()!!.getResources().getColor(R.color.dataOut)
        mColourPoint = getActivity()!!.getResources().getColor(android.R.color.black)

        val currentNightMode =
            getResources().getConfiguration().uiMode and Configuration.UI_MODE_NIGHT_MASK
        when (currentNightMode) {
            Configuration.UI_MODE_NIGHT_NO -> mTextColour =
                getActivity()!!.getResources().getColor(android.R.color.primary_text_light)

            Configuration.UI_MODE_NIGHT_YES -> mTextColour =
                getActivity()!!.getResources().getColor(android.R.color.primary_text_dark)
        }

        logScaleView.setOnCheckedChangeListener(CompoundButton.OnCheckedChangeListener { buttonView: CompoundButton?, isChecked: Boolean ->
            mLogScale = isChecked
            mChartAdapter.notifyDataSetChanged()
            requireActivity().getPreferences(Context.MODE_PRIVATE).edit()
                .putBoolean(PREF_USE_LOG, isChecked).apply()
        })


        return v
    }

    private val triggerRefresh: Runnable = object : Runnable {
        override fun run() {
            mChartAdapter.notifyDataSetChanged()
            mHandler.postDelayed(
                triggerRefresh,
                (OpenVPNManagement.mBytecountInterval * 1500).toLong()
            )
        }
    }

    override fun onResume() {
        super.onResume()

        VpnStatus.addByteCountListener(this)
        mHandler.postDelayed(
            triggerRefresh,
            (OpenVPNManagement.mBytecountInterval * 1500).toLong()
        )
    }

    override fun onPause() {
        super.onPause()

        mHandler.removeCallbacks(triggerRefresh)
        VpnStatus.removeByteCountListener(this)
    }

    override fun updateByteCount(`in`: Long, out: Long, diffIn: Long, diffOut: Long) {
        if (firstTs == 0L) firstTs = System.currentTimeMillis() / 100

        val now = (System.currentTimeMillis() / 100) - firstTs
        val interval = OpenVPNManagement.mBytecountInterval * 10
        val res = getActivity()!!.getResources()

        val netstat = String.format(
            getString(R.string.statusline_bytecount),
            OpenVPNService.humanReadableByteCount(`in`, false, res),
            OpenVPNService.humanReadableByteCount(
                diffIn / OpenVPNManagement.mBytecountInterval,
                true,
                res
            ),
            OpenVPNService.humanReadableByteCount(out, false, res),
            OpenVPNService.humanReadableByteCount(
                diffOut / OpenVPNManagement.mBytecountInterval,
                true,
                res
            )
        )

        requireActivity().runOnUiThread(object : Runnable {
            override fun run() {
                mHandler.removeCallbacks(triggerRefresh)
                mSpeedStatus.setText(netstat)
                mChartAdapter!!.notifyDataSetChanged()
                mHandler.postDelayed(
                    triggerRefresh,
                    (OpenVPNManagement.mBytecountInterval * 1500).toLong()
                )
            }
        })
    }

    private inner class ChartDataAdapter(context: Context, trafficData: MutableList<Int?>) :
        ArrayAdapter<Int?>(context, 0, trafficData) {
        private val mContext: Context?

        init {
            mContext = context
        }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            var convertView = convertView
            var holder: ViewHolder

            if (convertView == null) {

                convertView = LayoutInflater.from(mContext).inflate(
                    R.layout.graph_item, parent, false
                )
                holder = ViewHolder (convertView.findViewById<View?>(R.id.chart) as LineChart,
                convertView.findViewById<View?>(R.id.tvName) as TextView)
                convertView.setTag(holder)
            } else {
                holder = convertView.getTag() as ViewHolder
            }

            // apply styling
            // holder.chart.setValueTypeface(mTf);
            holder.chart.description.isEnabled = false
            holder.chart.isDrawGridBackgroundEnabled = false
            holder.chart.legend.textColor = mTextColour

            val xAxis = holder.chart.xAxis
            xAxis.position = XAxis.XAxisPosition.BOTTOM
            xAxis.isDrawGridLinesEnabled = false
            xAxis.isDrawAxisLineEnabled = true
            xAxis.textColor = mTextColour

            when (position) {
                TIME_PERIOD_HOURS -> holder.title.setText(R.string.avghour)
                TIME_PERIOD_MINUTES -> holder.title.setText(R.string.avgmin)
                else -> holder.title.setText(R.string.last5minutes)
            }

            xAxis.valueFormatter = object : IAxisValueFormatter  {
                override fun getFormattedValue(value: Float, axis: AxisBase): String {
                    when (position) {
                        TIME_PERIOD_HOURS -> return String.format(
                            Locale.getDefault(),
                            "%.0f\u2009h ago",
                            (xAxis.axisMaximum - value) / 10 / 3600
                        )

                        TIME_PERIOD_MINUTES -> return String.format(
                            Locale.getDefault(),
                            "%.0f\u2009m ago",
                            (xAxis.axisMaximum - value) / 10 / 60
                        )

                        else -> return String.format(
                            Locale.getDefault(),
                            "%.0f\u2009s ago",
                            (xAxis.axisMaximum - value) / 10
                        )
                    }
                }
            }
            xAxis.labelCount = 5

            val yAxis = holder.chart.axisLeft
            yAxis.labelCount = 5
            yAxis.isForceLabelsEnabled = false

            val res = requireContext().resources
            yAxis.valueFormatter = object : IAxisValueFormatter {
                override fun getFormattedValue(value: Float, axis: AxisBase): String {
                    var value = value
                    if (mLogScale && value < 2.1f) return "< 100\u2009bit/s"
                    if (mLogScale) value = 10.0.pow(value.toDouble()).toFloat() / 8

                    return OpenVPNService.humanReadableByteCount(value.toLong(), true, res)
                }
            }
            yAxis.textColor = mTextColour

            holder.chart.axisRight.isEnabled = false

            val data = getDataSet(position)
            val ymax = data.yMax

            if (mLogScale) {
                yAxis.axisMinimum = 2f
                yAxis.axisMaximum = ceil(ymax.toDouble()).toFloat()
                yAxis.labelCount = ceil((ymax - 2f).toDouble()).toInt()
            } else {
                yAxis.axisMinimum = 0f
                yAxis.resetAxisMaximum()
                yAxis.labelCount = 6
            }

            data.getDataSetByIndex(0)?.let {
                if (it.entryCount < 3)
                    holder.chart.data = null
                else
                    holder.chart.data = data
            }

            holder.chart.noDataText  = getString(R.string.notenoughdata)

            holder.chart.invalidate()

            //holder.chart.animateX(750);
            return convertView
        }

        fun getDataSet(timeperiod: Int): LineData {
            val dataIn = LinkedList<Entry<Nothing>>()
            val dataOut = LinkedList<Entry<Nothing>>()

            val interval: Long
            val totalInterval: Long

            var list: LinkedList<TrafficDatapoint>?
            when (timeperiod) {
                TIME_PERIOD_HOURS -> {
                    list = VpnStatus.trafficHistory.getHours()
                    interval = TrafficHistory.TIME_PERIOD_HOUR.toLong()
                    totalInterval = 0
                }

                TIME_PERIOD_MINUTES -> {
                    list = VpnStatus.trafficHistory.getMinutes()
                    interval = TrafficHistory.TIME_PERIOD_MINUTE.toLong()
                    totalInterval = TrafficHistory.TIME_PERIOD_HOUR * TrafficHistory.PERIODS_TO_KEEP
                }

                else -> {
                    list = VpnStatus.trafficHistory.getSeconds()
                    interval = (OpenVPNManagement.mBytecountInterval * 1000).toLong()
                    totalInterval =
                        TrafficHistory.TIME_PERIOD_MINUTE * TrafficHistory.PERIODS_TO_KEEP
                }
            }
            if (list.isEmpty()) {
                list = TrafficHistory.getDummyList()
            }


            var lastts: Long = 0
            val zeroValue: Float
            if (mLogScale) zeroValue = 2f
            else zeroValue = 0f

            val now = System.currentTimeMillis()


            var firstTimestamp: Long = 0
            var lastBytecountOut: Long = 0
            var lastBytecountIn: Long = 0

            for (tdp in list) {
                if (totalInterval != 0L && (now - tdp.timestamp) > totalInterval) continue

                if (firstTimestamp == 0L) {
                    firstTimestamp = list.peek().timestamp
                    lastBytecountIn = list.peek().`in`
                    lastBytecountOut = list.peek().out
                }

                val t = (tdp.timestamp - firstTimestamp) / 100f

                var `in` = (tdp.`in` - lastBytecountIn) / (interval / 1000).toFloat()
                var out = (tdp.out - lastBytecountOut) / (interval / 1000).toFloat()

                lastBytecountIn = tdp.`in`
                lastBytecountOut = tdp.out

                if (mLogScale) {
                    `in` = max(2f, log10((`in` * 8).toDouble()).toFloat())
                    out = max(2f, log10((out * 8).toDouble()).toFloat())
                }

                if (lastts > 0 && (tdp.timestamp - lastts > 2 * interval)) {
                    dataIn.add(Entry((lastts - firstTimestamp + interval) / 100f, zeroValue))
                    dataOut.add(Entry((lastts - firstTimestamp + interval) / 100f, zeroValue))

                    dataIn.add(Entry(t - interval / 100f, zeroValue))
                    dataOut.add(Entry(t - interval / 100f, zeroValue))
                }

                lastts = tdp.timestamp

                dataIn.add(Entry(t, `in`))
                dataOut.add(Entry(t, out))
            }
            if (lastts < now - interval) {
                if (now - lastts > 2 * interval * 1000) {
                    dataIn.add(Entry((lastts - firstTimestamp + interval * 1000) / 100f, zeroValue))
                    dataOut.add(
                        Entry(
                            (lastts - firstTimestamp + interval * 1000) / 100f,
                            zeroValue
                        )
                    )
                }

                dataIn.add(Entry(((now - firstTimestamp) / 100).toFloat(), zeroValue))
                dataOut.add(Entry(((now - firstTimestamp) / 100).toFloat(), zeroValue))
            }

            val dataSets = ArrayList<ILineDataSet<Nothing>>()


            val indata = LineDataSet(dataIn, getString(R.string.data_in))
            val outdata = LineDataSet(dataOut, getString(R.string.data_out))

            setLineDataAttributes(indata, mColourIn)
            setLineDataAttributes(outdata, mColourOut)

            dataSets.add(indata)
            dataSets.add(outdata)

            return LineData(dataSets)
        }

        fun setLineDataAttributes(dataSet: LineDataSet<Nothing>, colour: Int) {
            dataSet.lineWidth = 2f
            dataSet.circleRadius = 1f
            dataSet.isDrawCirclesEnabled = true
            dataSet.circleColor = mColourPoint
            dataSet.isDrawFilledEnabled = true
            dataSet.fillAlpha = 42
            dataSet.fillColor = colour
            dataSet.color = colour
            dataSet.mode = Mode.LINEAR

            dataSet.isDrawValuesEnabled = false
            dataSet.valueTextColor = mTextColour
        }
    }

    private data class ViewHolder (
        var chart: LineChart,
        var title: TextView
    )

    companion object {
        private const val PREF_USE_LOG = "useLogGraph"
        private const val TIME_PERIOD_SECDONS = 0
        private const val TIME_PERIOD_MINUTES = 1
        private const val TIME_PERIOD_HOURS = 2
    }
}
