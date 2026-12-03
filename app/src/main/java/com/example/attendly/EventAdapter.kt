package com.example.attendly

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class EventAdapter(
    private var eventList: List<Event>,
    private val onItemClick: (Event) -> Unit
) : RecyclerView.Adapter<EventAdapter.EventViewHolder>() {

    class EventViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val tvEventName: TextView = itemView.findViewById(R.id.tvItemEventName)
        val tvCapacity: TextView = itemView.findViewById(R.id.tvItemCapacity)
        val tvCategory: TextView = itemView.findViewById(R.id.tvItemCategory)
        val tvDateTime: TextView = itemView.findViewById(R.id.tvItemDateTime)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EventViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_event, parent, false)
        return EventViewHolder(view)
    }

    override fun onBindViewHolder(holder: EventViewHolder, position: Int) {
        val event = eventList[position]
        holder.tvEventName.text = event.name

        val isEnded = EventDateUtils.isEventEnded(event.dateTime)
        val isFull = event.capacity > 0 && event.joinedUsers.size >= event.capacity

        when {
            isEnded -> {
                holder.tvCapacity.text = "ENDED"
                holder.tvCapacity.setTextColor(Color.parseColor("#7A94A3"))
            }
            isFull -> {
                holder.tvCapacity.text = "FULL"
                holder.tvCapacity.setTextColor(Color.parseColor("#E35E60"))
            }
            else -> {
                holder.tvCapacity.text = "${event.joinedUsers.size}/${event.capacity}"
                holder.tvCapacity.setTextColor(Color.parseColor("#C7C589"))
            }
        }

        holder.tvCategory.text = "Category: ${event.category}"
        holder.tvDateTime.text = "Date & Time: ${event.dateTime}"

        holder.itemView.setOnClickListener {
            onItemClick(event)
        }
    }

    override fun getItemCount(): Int = eventList.size

    fun updateList(newList: List<Event>) {
        eventList = newList
        notifyDataSetChanged()
    }
}